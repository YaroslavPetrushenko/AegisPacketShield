package dev.aegisps.guard;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * Lock-free token bucket based on the Generic Cell Rate Algorithm (GCRA).
 *
 * <p>The bucket is represented by a single theoretical arrival time. This keeps
 * hot-path accounting allocation-free and avoids a global lock on the Netty event
 * loops. Time is supplied as nanoseconds by {@code nanoClock}; tests use a fake
 * clock, production uses {@link System#nanoTime()}.</p>
 */
public final class TokenBucket {
    private static final long UNINITIALIZED = Long.MIN_VALUE;

    private final long intervalNanos;
    private final long burstWindowNanos;
    private final LongSupplier nanoClock;
    private final AtomicLong theoreticalArrival = new AtomicLong(UNINITIALIZED);

    /**
     * @param permitsPerSecond refill rate, must be finite and greater than zero
     * @param burst            bucket capacity in tokens, must be finite and at least 1
     * @param nanoClock        monotonic nanosecond clock
     */
    public TokenBucket(double permitsPerSecond, double burst, LongSupplier nanoClock) {
        if (!Double.isFinite(permitsPerSecond) || permitsPerSecond <= 0.0) {
            throw new IllegalArgumentException("permitsPerSecond must be finite and > 0");
        }
        if (!Double.isFinite(burst) || burst < 1.0) {
            throw new IllegalArgumentException("burst must be finite and >= 1");
        }
        Objects.requireNonNull(nanoClock, "nanoClock");
        double rawInterval = 1_000_000_000.0 / permitsPerSecond;
        this.intervalNanos = Math.max(1L, (long) Math.ceil(rawInterval));
        double rawWindow = burst * (1_000_000_000.0 / permitsPerSecond);
        this.burstWindowNanos = Math.max(this.intervalNanos, (long) Math.ceil(rawWindow));
        this.nanoClock = nanoClock;
    }

    public boolean tryAcquire() {
        return tryAcquire(1);
    }

    /**
     * Tries to consume {@code permits} tokens without blocking.
     *
     * @param permits number of tokens, must be positive
     * @return true when the burst window allows the request at this instant
     */
    public boolean tryAcquire(int permits) {
        if (permits <= 0) {
            throw new IllegalArgumentException("permits must be > 0");
        }
        long now = nanoClock.getAsLong();
        while (true) {
            long current = theoreticalArrival.get();
            long base = current == UNINITIALIZED ? now : Math.max(current, now);
            long increment;
            long next;
            try {
                increment = Math.multiplyExact(intervalNanos, (long) permits);
                next = Math.addExact(base, increment);
            } catch (ArithmeticException overflow) {
                return false;
            }
            if (next - now > burstWindowNanos) {
                return false;
            }
            if (theoreticalArrival.compareAndSet(current, next)) {
                return true;
            }
        }
    }
}
