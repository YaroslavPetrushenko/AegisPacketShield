package dev.aegisps.guard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RateViolationLevelTest {
    @Test
    void burstAwardsOnlyOneLevelPerEpisode() {
        RateViolationLevel level = new RateViolationLevel();
        long episode = 1_000_000_000L;
        long decay = 60_000_000_000L;
        long now = 10_000_000_000L;
        for (int i = 0; i < 20; i++) {
            assertEquals(1, level.add(1, 5, episode, decay, now),
                    "a burst of dropped packets is one episode, not twenty levels");
        }
        assertEquals(1, level.add(1, 5, episode, decay, now + episode - 1));
        assertEquals(2, level.add(1, 5, episode, decay, now + episode));
        assertEquals(2, level.add(1, 5, episode, decay, now + 2 * episode - 1));
        assertEquals(3, level.add(1, 5, episode, decay, now + 2 * episode));
        assertEquals(4, level.add(1, 5, episode, decay, now + 3 * episode));
        assertEquals(5, level.add(1, 5, episode, decay, now + 4 * episode));
        assertEquals(5, level.add(1, 5, episode, decay, now + 5 * episode),
                "level is capped at kick-at");
    }

    @Test
    void sustainedEpisodesDecayThenKickAtThreshold() {
        RateViolationLevel level = new RateViolationLevel();
        long episode = 1_000_000_000L;
        long decay = 6_000_000_000L;
        long now = 10_000_000_000L;
        assertEquals(1, level.add(1, 5, episode, decay, now));
        assertEquals(2, level.add(1, 5, episode, decay, now + 1_300_000_000L));
        assertEquals(3, level.add(1, 5, episode, decay, now + 2_600_000_000L));
        assertEquals(4, level.add(1, 5, episode, decay, now + 3_900_000_000L));

        // 6.3 s quiet: one decay step (4 -> 3), then the next episode adds 1 -> 4.
        assertEquals(4, level.add(1, 5, episode, decay, now + 10_200_000_000L));
        // 1.3 s later the next episode adds 1 -> 5 without another decay step.
        assertEquals(5, level.add(1, 5, episode, decay, now + 11_500_000_000L));
    }

    @Test
    void levelResetsAfterEnoughQuietIntervals() {
        RateViolationLevel level = new RateViolationLevel();
        long episode = 1_000_000_000L;
        long decay = 10_000_000_000L;
        long now = 5_000_000_000L;
        assertEquals(1, level.add(1, 5, episode, decay, now));
        assertEquals(2, level.add(1, 5, episode, decay, now + episode));
        assertEquals(0, level.current(decay, now + 10 * decay));
        assertEquals(1, level.add(1, 5, episode, decay, now + 10 * decay + 5),
                "a fresh episode after full decay starts at one");
        assertEquals(0, level.current(decay, now + 11 * decay + 5));
    }
}
