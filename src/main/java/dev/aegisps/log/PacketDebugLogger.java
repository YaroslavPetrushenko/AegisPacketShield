package dev.aegisps.log;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Bounded, asynchronous, content-free packet debug log. Events are only
 * produced for players explicitly selected with /aps debug and each activation
 * has its own packet budget. When the disk cannot keep up, events are dropped
 * instead of stalling Netty threads.
 */
public final class PacketDebugLogger implements AutoCloseable {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final int QUEUE_CAPACITY = 4096;

    private final Logger logger;
    private final Path logDirectory;
    private final BlockingQueue<String> queue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicBoolean accepting = new AtomicBoolean();
    private volatile Thread writerThread;

    public PacketDebugLogger(Logger logger, Path logDirectory) {
        this.logger = logger;
        this.logDirectory = logDirectory;
    }

    public void start() {
        if (!accepting.compareAndSet(false, true)) {
            return;
        }
        Thread thread = new Thread(this::runWriter, "AegisPacketShield-DebugLogger");
        thread.setDaemon(true);
        writerThread = thread;
        thread.start();
    }

    public void log(String playerName, String ipKey, String packetName, String summary) {
        if (!accepting.get()) {
            return;
        }
        String line = "[" + playerName + "] [" + ipKey + "] " + packetName
                + (summary == null || summary.isBlank() ? "" : " " + summary);
        if (!queue.offer(line)) {
            dropped.incrementAndGet();
        }
    }

    private void runWriter() {
        LocalDate currentDate = null;
        BufferedWriter writer = null;
        try {
            while (accepting.get() || !queue.isEmpty()) {
                String line = queue.poll(250L, TimeUnit.MILLISECONDS);
                if (line == null) {
                    if (writer != null) {
                        writer.flush();
                    }
                    continue;
                }
                LocalDate today = LocalDate.now();
                if (writer == null || !today.equals(currentDate)) {
                    if (writer != null) {
                        writer.close();
                    }
                    Files.createDirectories(logDirectory);
                    Path file = logDirectory.resolve("packet-debug-" + today + ".log");
                    writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    currentDate = today;
                }
                writer.write(today + " " + TIME.format(LocalTime.now()) + " " + line);
                writer.newLine();
            }
        } catch (IOException | RuntimeException e) {
            logger.log(Level.WARNING, "AegisPacketShield: failed to write the packet debug log", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (writer != null) {
                try {
                    writer.close();
                } catch (IOException ignored) {
                    // shutting down
                }
            }
        }
    }

    @Override
    public void close() {
        accepting.set(false);
        Thread thread = writerThread;
        if (thread != null) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            try {
                long remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                if (remainingMillis > 0L) {
                    thread.join(remainingMillis);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (thread.isAlive()) {
                thread.interrupt();
            }
            writerThread = null;
        }
        long lost = dropped.getAndSet(0L);
        if (lost > 0L) {
            logger.warning("AegisPacketShield: packet debug log overflow, dropped events: " + lost);
        }
    }
}
