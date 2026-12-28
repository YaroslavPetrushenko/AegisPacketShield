package dev.aegisps.guard;

/**
 * Per-session violation level for rate-limit drops. Levels rise by at most one
 * point per configured episode regardless of how many excess packets/frames
 * that episode drops, and decay by one point per configured quiet interval.
 */
public final class RateViolationLevel {
    private int level;
    private long updatedAtNanos;
    private long lastAwardedAtNanos = Long.MIN_VALUE;

    public synchronized int add(
            int weight,
            int kickAt,
            long episodeNanos,
            long decayNanos,
            long nowNanos
    ) {
        decay(decayNanos, nowNanos);
        if (level <= 0) {
            updatedAtNanos = nowNanos;
        }
        if (lastAwardedAtNanos != Long.MIN_VALUE && episodeNanos > 0L
                && nowNanos - lastAwardedAtNanos < episodeNanos) {
            return level;
        }
        lastAwardedAtNanos = nowNanos;
        long cap = Math.max(1, kickAt);
        level = (int) Math.min(cap, (long) level + Math.max(1, weight));
        return level;
    }

    public synchronized int current(long decayNanos, long nowNanos) {
        decay(decayNanos, nowNanos);
        return level;
    }

    public synchronized void reset() {
        level = 0;
        updatedAtNanos = 0L;
        lastAwardedAtNanos = Long.MIN_VALUE;
    }

    private void decay(long decayNanos, long nowNanos) {
        if (level <= 0 || decayNanos <= 0L) {
            return;
        }
        long elapsed = nowNanos - updatedAtNanos;
        if (elapsed < decayNanos) {
            return;
        }
        long steps = elapsed / decayNanos;
        int decrease = (int) Math.min(level, Math.min(Integer.MAX_VALUE, steps));
        level -= decrease;
        if (level == 0) {
            updatedAtNanos = nowNanos;
        } else {
            updatedAtNanos += decrease * decayNanos;
        }
    }
}
