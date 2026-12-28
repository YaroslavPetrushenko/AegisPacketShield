package dev.aegisps.antibot;

import dev.aegisps.config.Settings.AntiBotConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EscalatingBlockPolicyTest {
    private static AntiBotConfig config(boolean enabled, boolean escalating, double multiplier,
                                         int maxSeconds, int memorySeconds) {
        return new AntiBotConfig(enabled, false, 0.25, 4.0, 30,
                escalating, multiplier, maxSeconds, memorySeconds, 50_000);
    }

    @Test
    void firstBlockUsesBaseThenRepeatsMultiplyAndCap() {
        long[] clock = {1_000L};
        EscalatingBlockPolicy policy = new EscalatingBlockPolicy(
                config(true, true, 2.0, 1_000, 3_600), () -> clock[0]);

        assertEquals(100L, policy.durationSeconds("203.0.113.7", 100L));
        assertEquals(200L, policy.durationSeconds("203.0.113.7", 100L));
        assertEquals(400L, policy.durationSeconds("203.0.113.7", 100L));
        assertEquals(800L, policy.durationSeconds("203.0.113.7", 100L));
        assertEquals(1_000L, policy.durationSeconds("203.0.113.7", 100L));
        assertEquals(1_000L, policy.durationSeconds("203.0.113.7", 100L));
        assertEquals(100L, policy.durationSeconds("203.0.113.8", 100L), "neighbors are independent");
    }

    @Test
    void quietMemoryWindowForgetsPreviousStrikes() {
        long[] clock = {10_000L};
        EscalatingBlockPolicy policy = new EscalatingBlockPolicy(
                config(true, true, 3.0, 10_000, 60), () -> clock[0]);

        assertEquals(50L, policy.durationSeconds("198.51.100.4", 50L));
        assertEquals(150L, policy.durationSeconds("198.51.100.4", 50L));
        clock[0] += 59_000L;
        assertEquals(450L, policy.durationSeconds("198.51.100.4", 50L));
        clock[0] += 60_000L;
        assertEquals(50L, policy.durationSeconds("198.51.100.4", 50L), "strikes expire after quiet memory");
    }

    @Test
    void forgetAndMaintenanceRemoveHistory() {
        long[] clock = {1_000L};
        EscalatingBlockPolicy policy = new EscalatingBlockPolicy(
                config(true, true, 2.0, 1_000, 60), () -> clock[0]);
        assertEquals(100L, policy.durationSeconds("192.0.2.1", 100L));
        assertEquals(200L, policy.durationSeconds("192.0.2.1", 100L));
        policy.forget("192.0.2.1");
        assertEquals(100L, policy.durationSeconds("192.0.2.1", 100L));

        assertEquals(100L, policy.durationSeconds("192.0.2.2", 100L));
        clock[0] += 60_000L;
        policy.maintenance(clock[0]);
        assertEquals(100L, policy.durationSeconds("192.0.2.2", 100L));
    }

    @Test
    void disabledModesAndEdgeDurationsKeepTheBaseDuration() {
        long[] clock = {1_000L};
        EscalatingBlockPolicy disabled = new EscalatingBlockPolicy(
                config(false, true, 2.0, 1_000, 60), () -> clock[0]);
        assertEquals(100L, disabled.durationSeconds("192.0.2.10", 100L));
        assertEquals(100L, disabled.durationSeconds("192.0.2.10", 100L));

        EscalatingBlockPolicy flat = new EscalatingBlockPolicy(
                config(true, false, 2.0, 1_000, 60), () -> clock[0]);
        assertEquals(100L, flat.durationSeconds("192.0.2.11", 100L));
        assertEquals(100L, flat.durationSeconds("192.0.2.11", 100L));

        EscalatingBlockPolicy multiplierOne = new EscalatingBlockPolicy(
                config(true, true, 1.0, 1_000, 60), () -> clock[0]);
        assertEquals(100L, multiplierOne.durationSeconds("192.0.2.12", 100L));
        assertEquals(100L, multiplierOne.durationSeconds("192.0.2.12", 100L));
        assertEquals(0L, multiplierOne.durationSeconds("192.0.2.12", 0L), "permanent stays permanent");
    }

    @Test
    void misconfiguredCapNeverShortensTheBaseDuration() {
        long[] clock = {1_000L};
        EscalatingBlockPolicy policy = new EscalatingBlockPolicy(
                config(true, true, 2.0, 50, 60), () -> clock[0]);
        assertEquals(100L, policy.durationSeconds("192.0.2.20", 100L));
        assertEquals(100L, policy.durationSeconds("192.0.2.20", 100L));
    }

    @Test
    void strikeHistoryPersistsAcrossRestartAndForget(@TempDir Path tempDir) throws Exception {
        File file = tempDir.resolve("block-strikes.yml").toFile();
        Logger logger = Logger.getLogger("aegis-strike-test");
        long[] clock = {1_000L};
        AntiBotConfig config = config(true, true, 2.0, 1_000, 3_600);

        EscalatingBlockPolicy first = new EscalatingBlockPolicy(
                config, () -> clock[0], new EscalatingBlockStore(file, logger));
        assertEquals(100L, first.durationSeconds("203.0.113.50", 100L));
        assertEquals(200L, first.durationSeconds("203.0.113.50", 100L));
        first.maintenance(clock[0]);
        assertTrue(file.isFile(), "maintenance must persist strike history");

        EscalatingBlockPolicy second = new EscalatingBlockPolicy(
                config, () -> clock[0], new EscalatingBlockStore(file, logger));
        assertEquals(400L, second.durationSeconds("203.0.113.50", 100L),
                "the third offense must continue from two persisted strikes");
        second.forget("203.0.113.50");
        second.flush();

        EscalatingBlockPolicy third = new EscalatingBlockPolicy(
                config, () -> clock[0], new EscalatingBlockStore(file, logger));
        assertEquals(100L, third.durationSeconds("203.0.113.50", 100L),
                "a persisted manual forget must reset the strike count");
    }

    @Test
    void expiredPersistedStrikesAndMalformedEntriesAreIgnored(@TempDir Path tempDir) throws Exception {
        File file = tempDir.resolve("block-strikes.yml").toFile();
        Logger logger = Logger.getLogger("aegis-strike-test");
        long[] clock = {1_000L};
        AntiBotConfig config = config(true, true, 2.0, 1_000, 60);

        EscalatingBlockPolicy first = new EscalatingBlockPolicy(
                config, () -> clock[0], new EscalatingBlockStore(file, logger));
        assertEquals(100L, first.durationSeconds("198.51.100.7", 100L));
        first.flush();

        clock[0] += 60_000L;
        EscalatingBlockPolicy expired = new EscalatingBlockPolicy(
                config, () -> clock[0], new EscalatingBlockStore(file, logger));
        assertEquals(100L, expired.durationSeconds("198.51.100.7", 100L),
                "strikes outside the memory window must not be restored");

        Files.writeString(file.toPath(), """
                strikes:
                - ip: '192.0.2.44'
                  strikes: 2
                  last-offense-at: 61000
                - ip: ''
                  strikes: 9
                  last-offense-at: 61000
                - ip: '192.0.2.45'
                  strikes: not-a-number
                  last-offense-at: 61000
                """);
        EscalatingBlockPolicy restored = new EscalatingBlockPolicy(
                config, () -> clock[0], new EscalatingBlockStore(file, logger));
        assertEquals(400L, restored.durationSeconds("192.0.2.44", 100L),
                "a valid persisted entry must continue escalating");
        assertEquals(100L, restored.durationSeconds("192.0.2.45", 100L),
                "malformed persisted entries must be ignored");
        assertEquals(100L, restored.durationSeconds("192.0.2.46", 100L),
                "missing entries must start fresh");
    }

    @Test
    void strikeCapEvictsOldestEntriesAndPersistsBoundedState(@TempDir Path tempDir) throws Exception {
        File file = tempDir.resolve("block-strikes.yml").toFile();
        Logger logger = Logger.getLogger("aegis-strike-test");
        long[] clock = {1_000L};
        AntiBotConfig capped = new AntiBotConfig(true, false, 0.25, 4.0, 30,
                true, 2.0, 1_000, 3_600, 100);
        EscalatingBlockPolicy policy = new EscalatingBlockPolicy(
                capped, () -> clock[0], new EscalatingBlockStore(file, logger));
        for (int i = 0; i < 150; i++) {
            clock[0] += 10L;
            assertEquals(100L, policy.durationSeconds("198.51.100." + i, 100L));
        }
        assertTrue(policy.trackedKeys() <= 100, "the configured cap must bound tracked guard keys");
        assertTrue(policy.evictions() > 0, "cap eviction must be counted");
        assertEquals("198.51.100.149", policy.snapshot(clock[0]).get(0).ipKey());
        policy.flush();

        EscalatingBlockPolicy restored = new EscalatingBlockPolicy(
                capped, () -> clock[0], new EscalatingBlockStore(file, logger));
        assertTrue(restored.trackedKeys() <= 100, "the cap must still hold after restart");
        assertEquals(100L, restored.durationSeconds("198.51.100.0", 100L),
                "the oldest evicted entry must start fresh");
        assertEquals(200L, restored.durationSeconds("198.51.100.149", 100L),
                "the newest entry must retain its strike");
    }

    @Test
    void snapshotSortsByStrikesThenRecencyAndDropsExpired() {
        long[] clock = {1_000L};
        EscalatingBlockPolicy policy = new EscalatingBlockPolicy(
                config(true, true, 2.0, 1_000, 60), () -> clock[0]);
        assertEquals(100L, policy.durationSeconds("198.51.100.10", 100L));
        clock[0] = 2_000L;
        assertEquals(100L, policy.durationSeconds("198.51.100.20", 100L));
        clock[0] = 3_000L;
        assertEquals(200L, policy.durationSeconds("198.51.100.20", 100L));

        var snapshot = policy.snapshot(clock[0]);
        assertEquals(2, snapshot.size());
        assertEquals("198.51.100.20", snapshot.get(0).ipKey());
        assertEquals(2, snapshot.get(0).strikes());
        assertEquals("198.51.100.10", snapshot.get(1).ipKey());

        clock[0] += 60_000L;
        assertTrue(policy.snapshot(clock[0]).isEmpty(), "expired entries must be hidden from snapshots");
    }

    @Test
    void clearAndForgetReturnCountsAndPersist(@TempDir Path tempDir) throws Exception {
        File file = tempDir.resolve("block-strikes.yml").toFile();
        Logger logger = Logger.getLogger("aegis-strike-clear-test");
        long[] clock = {1_000L};
        AntiBotConfig config = config(true, true, 2.0, 1_000, 3_600);
        EscalatingBlockPolicy policy = new EscalatingBlockPolicy(
                config, () -> clock[0], new EscalatingBlockStore(file, logger));
        assertEquals(100L, policy.durationSeconds("192.0.2.1", 100L));
        assertEquals(200L, policy.durationSeconds("192.0.2.1", 100L));
        assertEquals(100L, policy.durationSeconds("192.0.2.2", 100L));
        assertEquals(100L, policy.durationSeconds("192.0.2.3", 100L));
        assertEquals(3, policy.snapshot(clock[0]).size());

        assertTrue(policy.forget("192.0.2.1"));
        assertFalse(policy.forget("192.0.2.1"));
        assertEquals(2, policy.snapshot(clock[0]).size());
        assertEquals(2, policy.clear());
        assertEquals(0, policy.clear());
        assertTrue(policy.snapshot(clock[0]).isEmpty());
        assertEquals(100L, policy.durationSeconds("192.0.2.1", 100L),
                "a cleared key must restart at the base duration");
        policy.flush();

        EscalatingBlockPolicy restored = new EscalatingBlockPolicy(
                config, () -> clock[0], new EscalatingBlockStore(file, logger));
        assertEquals(1, restored.snapshot(clock[0]).size(),
                "only the offense recorded after clear may survive restart");
        assertEquals(200L, restored.durationSeconds("192.0.2.1", 100L));
        assertEquals(100L, restored.durationSeconds("192.0.2.2", 100L),
                "cleared history for untouched keys must stay cleared");
    }
}
