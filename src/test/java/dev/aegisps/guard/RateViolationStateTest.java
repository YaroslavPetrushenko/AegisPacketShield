package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RateViolationStateTest {
    private static Settings.RateFamilyPolicy policy(
            boolean enabled,
            Settings.RateAction action,
            int weight,
            int minVl,
            int maxVl,
            int decaySeconds
    ) {
        return new Settings.RateFamilyPolicy(
                enabled, action, weight, minVl, maxVl, 1, decaySeconds,
                "/say %player% %check%");
    }

    @Test
    void familiesKeepIndependentEpisodeGatedLevels() {
        RateViolationState state = new RateViolationState();
        Settings.RateFamilyPolicy movement = policy(
                true, Settings.RateAction.DROP, 2, 2, 6, 60);
        Settings.RateFamilyPolicy useItem = policy(
                true, Settings.RateAction.DROP, 1, 1, 3, 60);
        long second = 1_000_000_000L;

        RateViolationState.Decision first = state.record("movement", movement, true, 0L);
        assertFalse(first.kick());
        assertEquals(2, first.level());
        assertEquals(2, state.record("movement", movement, true, 50_000_000L).level());
        assertEquals(1, state.record("use-item", useItem, true, 100_000_000L).level());
        assertEquals(4, state.record("movement", movement, true, second).level());
        RateViolationState.Decision sixth = state.record("movement", movement, true, 2 * second);
        assertEquals(6, sixth.level());
        assertTrue(sixth.kick());
        assertEquals(2, state.record("use-item", useItem, true, 2 * second).level());
        assertEquals(3, state.record("use-item", useItem, true, 3 * second).level());
    }

    @Test
    void minimumFloorWeightAndQuietDecayAreApplied() {
        RateViolationState state = new RateViolationState();
        Settings.RateFamilyPolicy move = policy(
                true, Settings.RateAction.DROP, 1, 3, 5, 10);
        long second = 1_000_000_000L;
        assertEquals(3, state.record("movement", move, true, 0L).level());
        assertEquals(3, state.record("movement", move, true, second / 2).level());
        assertEquals(4, state.record("movement", move, true, second).level());
        // Two decay steps (10s each) lower the family to 2 before the next award.
        assertEquals(3, state.record("movement", move, true, 21 * second).level());
        assertEquals(2, state.current("movement", move, 31 * second));
    }

    @Test
    void actionKickAndDisabledOrGlobalVlOff() {
        RateViolationState state = new RateViolationState();
        Settings.RateFamilyPolicy kick = policy(
                true, Settings.RateAction.KICK, 1, 1, 5, 30);
        assertTrue(state.record("movement", kick, true, 0L).kick());
        Settings.RateFamilyPolicy disabled = policy(
                false, Settings.RateAction.KICK, 1, 1, 5, 30);
        assertFalse(state.record("movement", disabled, true, 0L).kick());
        Settings.RateFamilyPolicy drop = policy(
                true, Settings.RateAction.DROP, 1, 1, 100, 30);
        assertTrue(state.record("movement", drop, false, 0L).kick());
    }

    @Test
    void resetClearsAllFamilyLevels() {
        RateViolationState state = new RateViolationState();
        Settings.RateFamilyPolicy move = policy(
                true, Settings.RateAction.DROP, 1, 1, 5, 30);
        assertEquals(1, state.record("movement", move, true, 0L).level());
        state.reset();
        assertEquals(0, state.current("movement", move, 0L));
        assertEquals(1, state.record("movement", move, true, 0L).level());
    }
}
