package dev.aegisps.antibot;

import dev.aegisps.config.Settings.AntiBotConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EscalatingBlockPolicyTest {
    private static AntiBotConfig config(boolean enabled, boolean escalating, double multiplier,
                                         int maxSeconds, int memorySeconds) {
        return new AntiBotConfig(enabled, false, 0.25, 4.0, 30,
                escalating, multiplier, maxSeconds, memorySeconds);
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
}
