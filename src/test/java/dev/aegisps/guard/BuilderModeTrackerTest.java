package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuilderModeTrackerTest {
    private static Settings.BuilderModeConfig config(
            boolean enabled,
            boolean autoDetect,
            int threshold,
            int windowSeconds,
            int idleSeconds
    ) {
        return new Settings.BuilderModeConfig(
                enabled, "aegisps.builder", autoDetect, threshold,
                windowSeconds, idleSeconds, 4.0);
    }

    @Test
    void automaticModeNeedsThresholdWithinWindowAndExtendsWhilePlacing() {
        BuilderModeTracker tracker = new BuilderModeTracker();
        Settings.BuilderModeConfig config = config(true, true, 3, 2, 5);
        long second = 1_000_000_000L;

        assertFalse(tracker.recordPlacement(false, config, 0L));
        assertFalse(tracker.recordPlacement(false, config, second / 2));
        assertFalse(tracker.isActive(false, config, second));
        assertTrue(tracker.recordPlacement(false, config, second));
        assertTrue(tracker.isActive(false, config, second));
        assertTrue(tracker.isActive(false, config, 5 * second + 900_000_000L));
        assertFalse(tracker.isActive(false, config, 6 * second));

        // A placement while active refreshes the idle deadline without re-alerting.
        assertFalse(tracker.recordPlacement(false, config, 5 * second + 500_000_000L));
        assertTrue(tracker.isActive(false, config, 10 * second + 400_000_000L));
        assertFalse(tracker.isActive(false, config, 10 * second + 600_000_000L));

        tracker.reset();
        assertFalse(tracker.recordPlacement(false, config, 20 * second));
        assertFalse(tracker.recordPlacement(false, config, 20 * second + second / 2));
        assertTrue(tracker.recordPlacement(false, config, 21 * second));
    }

    @Test
    void placementCounterResetsWhenTheWindowExpires() {
        BuilderModeTracker tracker = new BuilderModeTracker();
        Settings.BuilderModeConfig config = config(true, true, 3, 2, 5);
        long second = 1_000_000_000L;

        assertFalse(tracker.recordPlacement(false, config, 0L));
        assertFalse(tracker.recordPlacement(false, config, second));
        assertFalse(tracker.recordPlacement(false, config, 2_100_000_000L));
        assertFalse(tracker.recordPlacement(false, config, 2_500_000_000L));
        assertTrue(tracker.recordPlacement(false, config, 2_900_000_000L));
    }

    @Test
    void manualPermissionAndDisabledOrAutoOffModes() {
        BuilderModeTracker tracker = new BuilderModeTracker();
        Settings.BuilderModeConfig manualOnly = config(true, false, 3, 2, 5);
        assertTrue(tracker.isActive(true, manualOnly, 0L));
        assertFalse(tracker.recordPlacement(true, manualOnly, 0L));
        assertFalse(tracker.isActive(false, manualOnly, 0L));
        assertFalse(tracker.recordPlacement(false, manualOnly, 0L));

        Settings.BuilderModeConfig disabled = config(false, true, 3, 2, 5);
        assertFalse(tracker.isActive(true, disabled, 0L));
        assertFalse(tracker.recordPlacement(false, disabled, 0L));
    }
}
