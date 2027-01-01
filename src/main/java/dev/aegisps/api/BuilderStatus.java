package dev.aegisps.api;

/**
 * Snapshot of builder/printer mode configuration and currently active sessions.
 * Manual permission holders and automatically detected builders are both
 * counted in {@code activeSessions}. The relaxation applies only to the
 * per-session use-item bucket; all other guards stay in force. Added in 2.28.0.
 */
public record BuilderStatus(
        boolean enabled,
        boolean autoDetect,
        int placeThreshold,
        int windowSeconds,
        int idleSeconds,
        double rateMultiplier,
        int activeSessions
) {
    public BuilderStatus {
        if (placeThreshold < 0 || windowSeconds < 0 || idleSeconds < 0 || activeSessions < 0) {
            throw new IllegalArgumentException("builder counters must not be negative");
        }
        if (!Double.isFinite(rateMultiplier) || rateMultiplier <= 0.0) {
            throw new IllegalArgumentException("rateMultiplier must be finite and positive");
        }
        if (enabled && (placeThreshold <= 0 || windowSeconds <= 0 || idleSeconds <= 0)) {
            throw new IllegalArgumentException(
                    "enabled builder mode requires positive threshold, window and idle periods");
        }
        if (!enabled && activeSessions != 0) {
            throw new IllegalArgumentException("disabled builder mode cannot have active sessions");
        }
    }

    public static BuilderStatus inactive() {
        return new BuilderStatus(false, false, 0, 0, 0, 1.0, 0);
    }
}
