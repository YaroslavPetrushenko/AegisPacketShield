package dev.aegisps.alert;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlertHistoryTest {
    @TempDir
    Path tempDir;

    private static Logger silentLogger() {
        Logger logger = Logger.getLogger("AegisAlertHistoryTest-" + System.nanoTime());
        logger.setUseParentHandlers(false);
        return logger;
    }

    @Test
    void recordsPersistAcrossRestartNewestFirst() throws Exception {
        Path file = tempDir.resolve("alerts-history.log");
        long now = 1_800_000_000_000L;
        AlertHistory history = new AlertHistory(file.toFile(), silentLogger(), true, 14, 5000);
        assertTrue(history.record("packet", "Blocked Steve (192.0.2.10) — rename-item", now));
        assertTrue(history.record("ip-ban", "Auto-blocked 192.0.2.10\tfor exploit\nnext line", now + 1000L));
        history.close();

        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        assertEquals(2, lines.size());
        assertTrue(lines.get(1).contains("for exploit next line"));

        AlertHistory reopened = new AlertHistory(file.toFile(), silentLogger(), true, 14, 5000);
        assertEquals(2, reopened.size());
        AlertRecord newest = reopened.page(1, 1).get(0);
        assertEquals("ip-ban", newest.category());
        assertEquals(now + 1000L, newest.timestampMillis());
        assertEquals("Auto-blocked 192.0.2.10 for exploit next line", newest.message());

        List<AlertRecord> page = reopened.page(1, 8);
        assertEquals("ip-ban", page.get(0).category());
        assertEquals("packet", page.get(1).category());
        assertTrue(reopened.page(2, 8).isEmpty());
        reopened.close();
    }

    @Test
    void retentionPrunesOldRecordsAndCapEvictsInBatch() throws Exception {
        Path file = tempDir.resolve("retention.log");
        long now = 1_800_000_000_000L;
        AlertHistory history = new AlertHistory(file.toFile(), silentLogger(), true, 2, 100);
        assertTrue(history.record("packet", "old", now - 3L * 86_400_000L));
        assertTrue(history.record("packet", "fresh", now));
        history.close();

        AlertHistory reopened = new AlertHistory(file.toFile(), silentLogger(), true, 2, 100);
        assertEquals(1, reopened.size());
        assertEquals("fresh", reopened.page(1, 8).get(0).message());
        reopened.close();

        Path capped = tempDir.resolve("capped.log");
        AlertHistory bounded = new AlertHistory(capped.toFile(), silentLogger(), true, 14, 4);
        for (int i = 0; i < 7; i++) {
            assertTrue(bounded.record("packet", "m" + i, now + i * 1000L));
        }
        assertEquals(3, bounded.size(), "cap trims in a batch to about 90%");
        assertEquals("m6", bounded.page(1, 8).get(0).message());
        assertEquals("m4", bounded.page(1, 8).get(2).message());
        bounded.close();

        List<String> persisted = Files.readAllLines(capped, StandardCharsets.UTF_8);
        assertEquals(3, persisted.size());
        assertTrue(persisted.get(2).contains("\tm6"));
    }

    @Test
    void disabledHistoryDoesNotRecordOrExposeRecords() {
        Path file = tempDir.resolve("disabled.log");
        AlertHistory history = new AlertHistory(file.toFile(), silentLogger(), false, 14, 5000);
        assertFalse(history.record("packet", "not persisted"));
        assertEquals(0, history.size());
        assertTrue(history.page(1, 8).isEmpty());
        history.close();
    }

    @Test
    void encodingRoundTripsBackslashesAndControlEscapes() {
        AlertRecord original = new AlertRecord(123456789L, "packet", "a\\b\tc\nd\re");
        AlertRecord decoded = AlertHistory.parse(AlertHistory.encode(original));
        assertEquals(original, decoded);
        assertEquals(null, AlertHistory.parse("not-a-valid-line"));
    }
}
