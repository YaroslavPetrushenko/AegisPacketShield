package dev.aegisps.antibot;

import dev.aegisps.config.Settings.AntiBotConfig;

import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Short-lived adaptive multiplier for per-IP and per-session token buckets.
 *
 * <p>Global bucket rejections add pressure points; pressure decays linearly over
 * the configured recovery period. The resulting rate scale is quantized to 5%
 * steps so hot-path token buckets are reconfigured only a handful of times per
 * incident. All methods are safe from Netty event loops.</p>
 */
public final class AdaptiveRateController {
    /** A frame dropped by the global frame bucket carries one quarter of a handshake rejection. */
    public static final double FRAME_DROP_WEIGHT = 0.25;
    private static final int STEPS = 20;

    private final LongSupplier nanoClock;
    private final Object lock = new Object();

    private volatile AntiBotConfig config;
    private volatile Pressure pressure = Pressure.NONE;

    public AdaptiveRateController(AntiBotConfig config, LongSupplier nanoClock) {
        this.config = Objects.requireNonNull(config, "config");
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
    }

    /**
     * Applies a new configuration and clears accumulated pressure. Existing
     * sessions rebuild their limits lazily when they next use a bucket.
     */
    public void reconfigure(AntiBotConfig newConfig) {
        Objects.requireNonNull(newConfig, "newConfig");
        synchronized (lock) {
            this.config = newConfig;
            pressure = Pressure.NONE;
        }
    }

    /** Clears pressure immediately, for example when an operator turns off attack mode. */
    public void reset() {
        synchronized (lock) {
            pressure = Pressure.NONE;
        }
    }

    /**
     * Records one global-bucket rejection.
     *
     * @param handshake true for a handshake rejection (1 point), false for a
     *                  dropped frame ({@value #FRAME_DROP_WEIGHT} point)
     * @return true when this call moved the controller from relaxed (100%) to tightened
     */
    public boolean recordOverload(boolean handshake) {
        AntiBotConfig current = config;
        if (!active(current)) {
            return false;
        }
        double weight = handshake ? 1.0 : FRAME_DROP_WEIGHT;
        synchronized (lock) {
            long now = nanoClock.getAsLong();
            Pressure decayed = decayLocked(pressure, now, current);
            boolean wasRelaxed = decayed.points() <= 0.0;
            double updated = Math.min(current.saturationPoints(), decayed.points() + weight);
            pressure = new Pressure(updated, now);
            return wasRelaxed && updated > 0.0;
        }
    }

    /**
     * Current rate multiplier in {@code [minRateScale, 1.0]}, quantized to 5% steps.
     */
    public double scale() {
        AntiBotConfig current = config;
        if (!active(current)) {
            return 1.0;
        }
        Pressure snapshot = pressure;
        if (snapshot.points() <= 0.0) {
            return 1.0;
        }
        long elapsed = nanoClock.getAsLong() - snapshot.lastUpdateNanos();
        long recoveryNanos = current.recoverySeconds() * 1_000_000_000L;
        if (elapsed >= recoveryNanos) {
            return 1.0;
        }
        double remaining = elapsed <= 0L ? 1.0
                : 1.0 - (double) elapsed / recoveryNanos;
        double decayed = snapshot.points() * Math.max(0.0, remaining);
        if (decayed <= 0.0) {
            return 1.0;
        }
        double fraction = Math.min(1.0, decayed / current.saturationPoints());
        double raw = 1.0 - (1.0 - current.minRateScale()) * fraction;
        double quantized = Math.floor(raw * STEPS + 1e-9) / STEPS;
        return Math.min(1.0, Math.max(current.minRateScale(), quantized));
    }

    private static Pressure decayLocked(Pressure previous, long now, AntiBotConfig current) {
        if (previous.points() <= 0.0) {
            return new Pressure(0.0, now);
        }
        long elapsed = now - previous.lastUpdateNanos();
        if (elapsed <= 0L) {
            return previous;
        }
        long recoveryNanos = current.recoverySeconds() * 1_000_000_000L;
        if (elapsed >= recoveryNanos) {
            return new Pressure(0.0, now);
        }
        return new Pressure(previous.points() * (1.0 - (double) elapsed / recoveryNanos), now);
    }

    private static boolean active(AntiBotConfig current) {
        return current.enabled() && current.adaptiveRateLimit();
    }

    private record Pressure(double points, long lastUpdateNanos) {
        private static final Pressure NONE = new Pressure(0.0, 0L);
    }
}
