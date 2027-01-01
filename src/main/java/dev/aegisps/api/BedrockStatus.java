package dev.aegisps.api;

/**
 * Snapshot of Geyser/Floodgate Bedrock profile configuration and sessions.
 * {@code floodgateAvailable} reports whether the optional Floodgate API classes
 * were found; {@code activeSessions} counts currently connected sessions
 * classified as Bedrock (by Floodgate or the explicit player list). Added in
 * 2.29.0.
 */
public record BedrockStatus(
        boolean enabled,
        boolean floodgateDetection,
        boolean floodgateAvailable,
        double rateMultiplier,
        int activeSessions
) {
    public BedrockStatus {
        if (activeSessions < 0) {
            throw new IllegalArgumentException("activeSessions must not be negative");
        }
        if (!Double.isFinite(rateMultiplier) || rateMultiplier < 1.0) {
            throw new IllegalArgumentException("rateMultiplier must be finite and at least 1.0");
        }
        if (!enabled && activeSessions != 0) {
            throw new IllegalArgumentException("disabled Bedrock profile cannot have active sessions");
        }
    }

    public static BedrockStatus inactive() {
        return new BedrockStatus(false, false, false, 1.0, 0);
    }
}
