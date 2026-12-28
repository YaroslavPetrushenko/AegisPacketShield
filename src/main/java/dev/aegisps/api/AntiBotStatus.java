package dev.aegisps.api;

/**
 * Snapshot of the adaptive anti-bot layer. {@code rateScale} is the current
 * multiplier for per-IP and per-session budgets (1.0 means full configured
 * limits, 0.25 means 25% of them). {@code adaptiveTightenings} counts
 * transitions from relaxed to tightened; {@code escalatedBlocks} counts
 * auto-blocks whose duration was multiplied above the configured base.
 */
public record AntiBotStatus(
        boolean enabled,
        double rateScale,
        long adaptiveTightenings,
        long escalatedBlocks
) {
    public AntiBotStatus {
        if (!Double.isFinite(rateScale) || rateScale <= 0.0 || rateScale > 1.0) {
            throw new IllegalArgumentException("rateScale must be finite and in (0, 1.0]");
        }
        if (adaptiveTightenings < 0L || escalatedBlocks < 0L) {
            throw new IllegalArgumentException("counters must not be negative");
        }
    }

    /** Current scale as a rounded whole percentage, for dashboards and status commands. */
    public int rateScalePercent() {
        return (int) Math.round(rateScale * 100.0);
    }

    /** True while the adaptive layer is below 100% of configured limits. */
    public boolean tightened() {
        return rateScale < 1.0;
    }

    public static AntiBotStatus inactive() {
        return new AntiBotStatus(false, 1.0, 0L, 0L);
    }
}
