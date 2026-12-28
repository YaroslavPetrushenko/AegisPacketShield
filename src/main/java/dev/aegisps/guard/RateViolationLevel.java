package dev.aegisps.guard;

/**
 * Per-session violation level for rate-limit drops. Levels rise with each
 * excess packet/frame and decay by one point per configured quiet interval.
 */
public final class RateViolationLevel {
    private int level;
    private long updatedAtNanos;

    public synchronized int add(int weight, int kickAt, long decayNanos, long nowNanos) {
        decay(decayNanos, nowNanos);
        if (level <= 0) {
            updatedAtNanos = nowNanos;
        }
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
