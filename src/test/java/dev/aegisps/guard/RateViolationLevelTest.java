package dev.aegisps.guard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RateViolationLevelTest {
    @Test
    void levelAccumulatesCapsAndDecaysOnePointPerInterval() {
        RateViolationLevel level = new RateViolationLevel();
        long decay = 1_000_000_000L;
        long now = 10_000_000_000L;
        for (int expected = 1; expected <= 5; expected++) {
            assertEquals(expected, level.add(1, 5, decay, now));
        }
        assertEquals(5, level.add(1, 5, decay, now), "level is capped at kick-at");

        assertEquals(4, level.current(decay, now + decay));
        assertEquals(3, level.current(decay, now + 2 * decay));
        assertEquals(2, level.current(decay, now + 3 * decay));
        assertEquals(3, level.add(1, 5, decay, now + 3 * decay),
                "a violation after decay starts from the decayed level");
    }

    @Test
    void levelResetsAfterEnoughQuietIntervals() {
        RateViolationLevel level = new RateViolationLevel();
        long decay = 1_000_000_000L;
        long now = 5_000_000_000L;
        assertEquals(1, level.add(1, 5, decay, now));
        assertEquals(2, level.add(1, 5, decay, now + 1));
        assertEquals(0, level.current(decay, now + 10 * decay));
        assertEquals(1, level.add(1, 5, decay, now + 10 * decay + 5),
                "a fresh violation after full decay starts at one");
        assertEquals(0, level.current(decay, now + 11 * decay + 5));
    }
}
