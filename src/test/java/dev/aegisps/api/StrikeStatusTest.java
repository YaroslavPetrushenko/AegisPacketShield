package dev.aegisps.api;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StrikeStatusTest {
    @Test
    void strikeInfoValidatesAndExposesFields() {
        Instant now = Instant.parse("2026-12-28T10:00:00Z");
        StrikeInfo info = new StrikeInfo("203.0.113.7", 3, now);
        assertEquals("203.0.113.7", info.ipGuardKey());
        assertEquals(3, info.strikes());
        assertEquals(now, info.lastOffense());

        assertThrows(NullPointerException.class, () -> new StrikeInfo(null, 1, now));
        assertThrows(IllegalArgumentException.class, () -> new StrikeInfo(" ", 1, now));
        assertThrows(IllegalArgumentException.class, () -> new StrikeInfo("203.0.113.7", 0, now));
        assertThrows(NullPointerException.class, () -> new StrikeInfo("203.0.113.7", 1, null));
    }

    @Test
    void strikeStatusValidatesAndProvidesInactiveSnapshot() {
        StrikeStatus inactive = StrikeStatus.inactive();
        assertEquals(0, inactive.trackedEntries());
        assertEquals(0, inactive.maxEntries());
        assertEquals(0L, inactive.evictions());

        StrikeStatus active = new StrikeStatus(17, 50_000, 4L);
        assertEquals(17, active.trackedEntries());
        assertEquals(50_000, active.maxEntries());
        assertEquals(4L, active.evictions());

        assertThrows(IllegalArgumentException.class, () -> new StrikeStatus(-1, 50_000, 0L));
        assertThrows(IllegalArgumentException.class, () -> new StrikeStatus(1, -1, 0L));
        assertThrows(IllegalArgumentException.class, () -> new StrikeStatus(1, 50_000, -1L));
    }
}
