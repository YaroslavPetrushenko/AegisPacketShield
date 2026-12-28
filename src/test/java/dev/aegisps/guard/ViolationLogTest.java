package dev.aegisps.guard;

import dev.aegisps.api.ViolationRecord;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ViolationLogTest {
    private static ViolationRecord record(int index) {
        return new ViolationRecord(Instant.ofEpochSecond(index), "player" + index,
                "127.0.0.1", "check-" + index, "detail");
    }

    @Test
    void returnsNewestFirstAndOverwritesOldestEntries() {
        ViolationLog log = new ViolationLog(3);
        for (int i = 1; i <= 5; i++) {
            log.add(record(i));
        }
        assertEquals(3, log.size());
        assertEquals(2, log.recent(2).size());
        assertEquals("check-5", log.recent(2).get(0).check());
        assertEquals("check-4", log.recent(2).get(1).check());
        assertEquals(5, log.recent(100).get(0).timestamp().getEpochSecond());
        assertEquals(3, log.recent(100).get(2).timestamp().getEpochSecond());
    }

    @Test
    void ignoresNullsAndNonPositiveLimits() {
        ViolationLog log = new ViolationLog(2);
        log.add(null);
        log.add(record(1));
        assertTrue(log.recent(0).isEmpty());
        assertTrue(log.recent(-5).isEmpty());
        assertEquals(1, log.recent(10).size());
    }
}
