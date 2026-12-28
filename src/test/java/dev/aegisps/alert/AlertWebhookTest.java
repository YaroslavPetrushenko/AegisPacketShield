package dev.aegisps.alert;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlertWebhookTest {
    private static Logger silentLogger() {
        Logger logger = Logger.getLogger("AegisAlertWebhookTest-" + System.nanoTime());
        logger.setUseParentHandlers(false);
        return logger;
    }

    private static HttpServer server(com.sun.net.httpserver.HttpHandler handler) throws IOException {
        HttpServer server = HttpServer.create(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/hook", handler);
        server.start();
        return server;
    }

    private static String url(HttpServer server, String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    @Test
    void postsDiscordCompatibleJsonAsynchronously() throws Exception {
        AtomicReference<String> received = new AtomicReference<>();
        CountDownLatch delivered = new CountDownLatch(1);
        HttpServer server = server(exchange -> {
            try {
                received.set(readBody(exchange));
                exchange.sendResponseHeaders(204, -1);
            } finally {
                exchange.close();
                delivered.countDown();
            }
        });
        try {
            String target = url(server, "/hook/secret-token");
            try (AlertWebhook webhook = new AlertWebhook(silentLogger(), target)) {
                assertTrue(webhook.send("Blocked Steve — rename-item length 65 > 64"));
                assertTrue(delivered.await(5, TimeUnit.SECONDS), "local webhook should receive a request");
            }
            String body = received.get();
            assertTrue(body.contains("\"content\":\"Blocked Steve — rename-item length 65 > 64\""));
            assertTrue(body.endsWith("\"allowed_mentions\":{\"parse\":[]}}"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void retriesTransientServerErrorsAndThenSucceeds() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        CountDownLatch delivered = new CountDownLatch(1);
        HttpServer server = server(exchange -> {
            try {
                readBody(exchange);
                int attempt = attempts.incrementAndGet();
                exchange.sendResponseHeaders(attempt == 1 ? 500 : 204, -1);
                if (attempt >= 2) {
                    delivered.countDown();
                }
            } finally {
                exchange.close();
            }
        });
        try {
            try (AlertWebhook webhook = new AlertWebhook(silentLogger(), url(server, "/hook"))) {
                assertTrue(webhook.send("retry me"));
                assertTrue(delivered.await(5, TimeUnit.SECONDS), "second attempt should succeed");
            }
            assertEquals(2, attempts.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectedDeliveryIsLoggedWithoutTheSecretUrl() throws Exception {
        CountDownLatch received = new CountDownLatch(1);
        HttpServer server = server(exchange -> {
            try {
                readBody(exchange);
                exchange.sendResponseHeaders(400, -1);
            } finally {
                exchange.close();
                received.countDown();
            }
        });
        CapturingHandler capture = new CapturingHandler();
        Logger logger = silentLogger();
        logger.setLevel(Level.ALL);
        logger.addHandler(capture);
        try {
            String secretPath = "/hook/super-secret-token";
            String target = url(server, secretPath);
            try (AlertWebhook webhook = new AlertWebhook(logger, target)) {
                assertTrue(webhook.send("bad request"));
                assertTrue(received.await(5, TimeUnit.SECONDS));
                assertTrue(capture.warning.await(5, TimeUnit.SECONDS), "rejection should be logged");
            }
            assertTrue(capture.records.stream().anyMatch(record ->
                    record.getMessage().contains("webhook alert delivery rejected (HTTP 400)")));
            for (LogRecord record : capture.records) {
                assertFalse(record.getMessage().contains("super-secret-token"));
                assertFalse(record.getMessage().contains(target));
            }
        } finally {
            logger.removeHandler(capture);
            server.stop(0);
        }
    }

    @Test
    void payloadEscapesTextStripsControlsAndTruncatesToDiscordBudget() {
        String input = "quote\" slash\\ line\ncontrol\u0001 " + "x".repeat(3000);
        String json = AlertWebhook.payload(input);
        assertTrue(json.startsWith("{\"content\":\"quote\\\" slash\\\\ line control "));
        assertFalse(json.contains("\u0001"));
        assertTrue(json.length() < 2000, "content is capped below Discord's 2000-char limit");
        assertTrue(json.endsWith("…\",\"allowed_mentions\":{\"parse\":[]}}"));
        assertTrue(AlertWebhook.payload("   ").startsWith("{\"content\":\"\""));
    }

    @Test
    void emptyWebhookDoesNotEnqueue() {
        try (AlertWebhook webhook = new AlertWebhook(silentLogger(), "")) {
            assertFalse(webhook.isConfigured());
            assertFalse(webhook.send("ignored"));
        }
    }

    private static final class CapturingHandler extends Handler {
        private final List<LogRecord> records = new CopyOnWriteArrayList<>();
        private final CountDownLatch warning = new CountDownLatch(1);

        @Override
        public void publish(LogRecord record) {
            records.add(record);
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warning.countDown();
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }
}
