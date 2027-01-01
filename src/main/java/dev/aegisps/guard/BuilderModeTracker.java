package dev.aegisps.guard;

import dev.aegisps.config.Settings;

/**
 * Per-session builder/printer activation state. Manual mode comes from the
 * session's permission. Automatic mode counts repeated block-placement packets
 * inside a short window, activates for the idle period, and refreshes that
 * period after every further placement without emitting another activation.
 */
public final class BuilderModeTracker {
    private long windowStartNanos = Long.MIN_VALUE;
    private int placementsInWindow;
    private long activeUntilNanos = Long.MIN_VALUE;

    /**
     * Records one block-placement attempt.
     *
     * @return true only when automatic detection transitions from inactive to active
     */
    public synchronized boolean recordPlacement(
            boolean manual,
            Settings.BuilderModeConfig config,
            long nowNanos
    ) {
        if (config == null || !config.enabled() || manual || !config.autoDetect()) {
            return false;
        }
        if (autoActive(config, nowNanos)) {
            activeUntilNanos = nowNanos + idleNanos(config);
            return false;
        }
        long windowNanos = config.windowSeconds() * 1_000_000_000L;
        if (windowStartNanos == Long.MIN_VALUE || nowNanos - windowStartNanos >= windowNanos) {
            windowStartNanos = nowNanos;
            placementsInWindow = 0;
        }
        placementsInWindow++;
        if (placementsInWindow >= config.placeThreshold()) {
            activeUntilNanos = nowNanos + idleNanos(config);
            placementsInWindow = 0;
            windowStartNanos = Long.MIN_VALUE;
            return true;
        }
        return false;
    }

    /** Manual builder permission is immediately active; automatic mode needs prior activation. */
    public synchronized boolean isActive(
            boolean manual,
            Settings.BuilderModeConfig config,
            long nowNanos
    ) {
        if (config == null || !config.enabled()) {
            return false;
        }
        return manual || autoActive(config, nowNanos);
    }

    public synchronized void reset() {
        windowStartNanos = Long.MIN_VALUE;
        placementsInWindow = 0;
        activeUntilNanos = Long.MIN_VALUE;
    }

    private boolean autoActive(Settings.BuilderModeConfig config, long nowNanos) {
        return config.autoDetect()
                && activeUntilNanos != Long.MIN_VALUE
                && nowNanos - activeUntilNanos < 0L;
    }

    private static long idleNanos(Settings.BuilderModeConfig config) {
        return config.idleSeconds() * 1_000_000_000L;
    }
}
