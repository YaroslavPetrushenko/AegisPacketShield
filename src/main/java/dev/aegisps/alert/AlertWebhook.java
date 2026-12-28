package dev.aegisps.alert;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

/**
 * Optional Discord-compatible webhook delivery. The URL is a secret and is
 * never included in logs or exception text. One daemon worker, a bounded queue
 * and limited retries keep outages from affecting packet handling threads.
 */
public final class AlertWebhook implements AutoCloseable {
    static final int MAX_CONTENT_CHARS = 1900;
    private static final int MAX_PENDING = 64;
    private static final int MAX_ATTEMPTS = 3;
    private static final long INITIAL_BACKOFF_MILLIS = 300L;

    private final Logger logger;
    private final HttpClient client;
    private final ThreadPoolExecutor executor;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicLong lastQueueWarningNanos = new AtomicLong(Long.MIN_VALUE);
    private volatile String url;

    public AlertWebhook(Logger logger, String initialUrl) {
        this.logger = logger;
        this.url = initialUrl == null ? "" : initialUrl;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.executor = new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(MAX_PENDING),
                runnable -> {
                    Thread thread = new Thread(runnable, "AegisPacketShield-Webhook");
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy()
        );
    }

    /** Changes the destination on reload. Already queued alerts keep their captured URL. */
    public void setUrl(String newUrl) {
        String normalized = newUrl == null ? "" : newUrl.strip();
        if (!normalized.equals(url)) {
            url = normalized;
        }
    }

    public boolean isConfigured() {
        return !url.isEmpty();
    }

    /** Enqueues one content-free alert. Never blocks the caller or throws on an outage. */
    public boolean send(String message) {
        if (closed.get() || message == null || message.isBlank()) {
            return false;
        }
        String target = url;
        if (target.isEmpty()) {
            return false;
        }
        String body = payload(message);
        try {
            executor.execute(() -> deliver(target, body));
            return true;
        } catch (RejectedExecutionException e) {
            long now = System.nanoTime();
            long previous = lastQueueWarningNanos.get();
            if ((previous == Long.MIN_VALUE || now - previous >= 60_000_000_000L)
                    && lastQueueWarningNanos.compareAndSet(previous, now)) {
                logger.warning("AegisPacketShield: webhook alert queue is full; notification dropped");
            }
            return false;
        }
    }

    private void deliver(String target, String body) {
        if (target == null || !target.equals(url)) {
            return;
        }
        URI uri;
        try {
            uri = URI.create(target);
        } catch (IllegalArgumentException e) {
            logger.warning("AegisPacketShield: webhook alert URL is invalid");
            return;
        }
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .header("User-Agent", "AegisPacketShield")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException | SecurityException e) {
            logger.warning("AegisPacketShield: webhook alert request is invalid ("
                    + e.getClass().getSimpleName() + ")");
            return;
        }

        String lastFailure = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
                int status = response.statusCode();
                if (status >= 200 && status < 300) {
                    return;
                }
                lastFailure = "HTTP " + status;
                if (status != 429 && status < 500) {
                    logger.warning("AegisPacketShield: webhook alert delivery rejected (" + lastFailure + ")");
                    return;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                // Do not log exception text: transport messages may contain the secret URL.
                lastFailure = e.getClass().getSimpleName();
            }
            if (attempt < MAX_ATTEMPTS) {
                try {
                    Thread.sleep(INITIAL_BACKOFF_MILLIS << (attempt - 1));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        logger.warning("AegisPacketShield: webhook alert delivery failed after "
                + MAX_ATTEMPTS + " attempts (" + lastFailure + ")");
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(2L, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }

    static String payload(String message) {
        String content = truncate(stripControl(message), MAX_CONTENT_CHARS);
        return "{\"content\":\"" + jsonEscape(content)
                + "\",\"allowed_mentions\":{\"parse\":[]}}";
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

    static String jsonEscape(String input) {
        StringBuilder out = new StringBuilder(input.length() + 16);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }
}
