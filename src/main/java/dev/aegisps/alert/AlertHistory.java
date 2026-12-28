package dev.aegisps.alert;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Bounded, time-retained and asynchronously persisted security-alert history.
 * The newest records are also kept in memory for operator commands. Disk work
 * runs on one daemon writer so alerts never perform file I/O on packet threads.
 */
public final class AlertHistory implements AutoCloseable {
    static final String FILE_NAME = "alerts-history.log";
    static final int MAX_MESSAGE_CHARS = 2000;
    static final int MAX_CATEGORY_CHARS = 64;
    private static final int WRITER_QUEUE_CAPACITY = 4096;
    private static final long MILLIS_PER_DAY = 86_400_000L;

    private final File file;
    private final Logger logger;
    private final Object lock = new Object();
    private final ArrayDeque<AlertRecord> records = new ArrayDeque<>();
    private final ThreadPoolExecutor writer;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicLong droppedWrites = new AtomicLong();

    private volatile boolean enabled;
    private volatile int retentionDays;
    private volatile int maxEntries;

    public AlertHistory(
            File file,
            Logger logger,
            boolean enabled,
            int retentionDays,
            int maxEntries
    ) {
        this.file = file;
        this.logger = logger;
        this.enabled = enabled;
        this.retentionDays = retentionDays;
        this.maxEntries = maxEntries;
        this.writer = new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(WRITER_QUEUE_CAPACITY),
                runnable -> {
                    Thread thread = new Thread(runnable, "AegisPacketShield-AlertHistory");
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy()
        );
        boolean existed = file.isFile();
        load(System.currentTimeMillis());
        if (existed) {
            synchronized (lock) {
                submitRewriteLocked(System.currentTimeMillis());
            }
        }
    }

    /**
     * Records an alert as one persisted entry. Returns false when history is
     * disabled, the journal is closed, or the message is empty.
     */
    public boolean record(String category, String message) {
        return record(category, message, System.currentTimeMillis());
    }

    /** Testable variant with an injected timestamp. */
    public boolean record(String category, String message, long nowMillis) {
        String safeCategory = truncate(stripControl(category == null ? "alert" : category), MAX_CATEGORY_CHARS);
        if (safeCategory.isEmpty()) {
            safeCategory = "alert";
        }
        String safeMessage = truncate(stripControl(message == null ? "" : message), MAX_MESSAGE_CHARS);
        if (safeMessage.isEmpty()) {
            return false;
        }
        AlertRecord record = new AlertRecord(nowMillis, safeCategory, safeMessage);
        synchronized (lock) {
            if (!enabled || closed.get()) {
                return false;
            }
            records.addLast(record);
            boolean rewrite = trimLocked(nowMillis);
            if (rewrite) {
                submitRewriteLocked(nowMillis);
            } else {
                submitAppendLocked(record);
            }
            return true;
        }
    }

    /** Updates retention/collection policy and compacts the persisted file when it changes. */
    public void configure(boolean enabled, int retentionDays, int maxEntries, long nowMillis) {
        synchronized (lock) {
            if (closed.get()) {
                return;
            }
            boolean changed = this.enabled != enabled
                    || this.retentionDays != retentionDays
                    || this.maxEntries != maxEntries;
            this.enabled = enabled;
            this.retentionDays = retentionDays;
            this.maxEntries = maxEntries;
            boolean trimmed = trimLocked(nowMillis);
            if (changed || trimmed) {
                submitRewriteLocked(nowMillis);
            }
        }
    }

    public int size() {
        synchronized (lock) {
            return records.size();
        }
    }

    /**
     * Returns one newest-first page. Page numbers below one or beyond the end
     * return an empty list; callers validate the bounds for user-facing errors.
     */
    public List<AlertRecord> page(int page, int pageSize) {
        if (page < 1 || pageSize < 1) {
            return List.of();
        }
        long skip = (long) (page - 1) * pageSize;
        synchronized (lock) {
            if (skip >= records.size()) {
                return List.of();
            }
            List<AlertRecord> result = new ArrayList<>(Math.min(pageSize, records.size()));
            Iterator<AlertRecord> iterator = records.descendingIterator();
            long index = 0L;
            while (iterator.hasNext() && result.size() < pageSize) {
                AlertRecord record = iterator.next();
                if (index++ >= skip) {
                    result.add(record);
                }
            }
            return Collections.unmodifiableList(result);
        }
    }

    public long droppedWrites() {
        return droppedWrites.get();
    }

    @Override
    public void close() {
        synchronized (lock) {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            submitRewriteLocked(System.currentTimeMillis());
        }
        writer.shutdown();
        try {
            if (!writer.awaitTermination(5L, TimeUnit.SECONDS)) {
                writer.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            writer.shutdownNow();
        }
    }

    private boolean trimLocked(long nowMillis) {
        boolean changed = false;
        long cutoff = nowMillis - retentionDays * MILLIS_PER_DAY;
        while (!records.isEmpty() && records.peekFirst().timestampMillis() < cutoff) {
            records.removeFirst();
            changed = true;
        }
        if (records.size() > maxEntries) {
            int target = Math.max(1, maxEntries * 9 / 10);
            while (records.size() > target) {
                records.removeFirst();
                changed = true;
            }
        }
        return changed;
    }

    private void load(long nowMillis) {
        if (!file.isFile()) {
            return;
        }
        int malformed = 0;
        try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                AlertRecord record = parse(line);
                if (record == null) {
                    malformed++;
                } else {
                    records.addLast(record);
                }
            }
        } catch (IOException e) {
            logger.log(Level.WARNING, "AegisPacketShield: failed to read " + FILE_NAME, e);
        }
        synchronized (lock) {
            trimLocked(nowMillis);
        }
        if (malformed > 0) {
            logger.warning("AegisPacketShield: skipped malformed entries in " + FILE_NAME + ": " + malformed);
        }
    }

    private void submitAppendLocked(AlertRecord record) {
        String line = encode(record);
        submit(() -> append(line));
    }

    private void submitRewriteLocked(long nowMillis) {
        List<AlertRecord> snapshot;
        synchronized (lock) {
            trimLocked(nowMillis);
            snapshot = List.copyOf(records);
        }
        submit(() -> rewrite(snapshot));
    }

    private void submit(Runnable task) {
        try {
            writer.execute(task);
        } catch (RejectedExecutionException e) {
            droppedWrites.incrementAndGet();
        }
    }

    private void append(String line) {
        try {
            ensureParent();
            Files.writeString(
                    file.toPath(),
                    line + "\n",
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.APPEND
            );
        } catch (IOException | RuntimeException e) {
            logger.log(Level.WARNING, "AegisPacketShield: failed to append " + FILE_NAME, e);
        }
    }

    private void rewrite(List<AlertRecord> snapshot) {
        Path target = file.toPath();
        Path temporary = target.resolveSibling(file.getName() + ".tmp");
        try {
            ensureParent();
            try (BufferedWriter out = Files.newBufferedWriter(
                    temporary,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE
            )) {
                for (AlertRecord record : snapshot) {
                    out.write(encode(record));
                    out.write('\n');
                }
            }
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            logger.log(Level.WARNING, "AegisPacketShield: failed to rewrite " + FILE_NAME, e);
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException ignored) {
                // best effort cleanup
            }
        }
    }

    private void ensureParent() {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IllegalStateException("Could not create alert-history directory");
        }
    }

    static String encode(AlertRecord record) {
        return record.timestampMillis() + "\t" + escape(record.category()) + "\t" + escape(record.message());
    }

    static AlertRecord parse(String line) {
        String[] fields = line.split("\t", 3);
        if (fields.length != 3) {
            return null;
        }
        try {
            long timestamp = Long.parseLong(fields[0]);
            String category = unescape(fields[1]);
            String message = unescape(fields[2]);
            if (category.isEmpty() || message.isEmpty()) {
                return null;
            }
            return new AlertRecord(timestamp, category, message);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String escape(String value) {
        StringBuilder out = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '\t' -> out.append("\\t");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    static String unescape(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '\\' || i + 1 >= value.length()) {
                out.append(c);
                continue;
            }
            char next = value.charAt(++i);
            switch (next) {
                case '\\' -> out.append('\\');
                case 't' -> out.append('\t');
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                default -> {
                    out.append('\\');
                    out.append(next);
                }
            }
        }
        return out.toString();
    }

    static String stripControl(String input) {
        StringBuilder out = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '\n' || c == '\r' || c == '\t') {
                out.append(' ');
            } else if (c >= 0x20 && c != 0x7F) {
                out.append(c);
            }
        }
        return out.toString().strip();
    }

    static String truncate(String input, int maxCodePoints) {
        if (maxCodePoints <= 0) {
            return "";
        }
        int count = input.codePointCount(0, input.length());
        if (count <= maxCodePoints) {
            return input;
        }
        int end = input.offsetByCodePoints(0, maxCodePoints - 1);
        return input.substring(0, end) + "…";
    }
}
