package dev.aegisps.guard;

/**
 * Violation level for rate-limit drops. Levels rise at most once per configured
 * episode regardless of how many excess packets/frames that episode drops,
 * by the configured weight with an optional minimum floor, and decay by one
 * point per configured quiet interval.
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
        return add(weight, 0, kickAt, episodeNanos, decayNanos, nowNanos);
    }

    public synchronized int add(
            int weight,
            int minVl,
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
        long next = (long) level + Math.max(1, weight);
        long floor = Math.max(0L, Math.min(cap, minVl));
        level = (int) Math.max(floor, Math.min(cap, next));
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
