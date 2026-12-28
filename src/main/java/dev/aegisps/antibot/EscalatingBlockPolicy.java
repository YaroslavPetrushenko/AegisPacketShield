package dev.aegisps.antibot;

import dev.aegisps.config.Settings.AntiBotConfig;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * In-memory escalation for repeated automatic IP blocks. The first auto-block
 * uses the configured base duration; each further offense from the same guard
 * key inside the memory window multiplies it, up to the configured cap. A manual
 * unban or a quiet memory window forgets the history.
 */
public final class EscalatingBlockPolicy {
    private static final int MAX_STRIKES = 31;

    private final LongSupplier millisecondClock;
    private final ConcurrentHashMap<String, StrikeState> strikes = new ConcurrentHashMap<>();
    private volatile AntiBotConfig config;

    public EscalatingBlockPolicy(AntiBotConfig config, LongSupplier millisecondClock) {
        this.config = Objects.requireNonNull(config, "config");
        this.millisecondClock = Objects.requireNonNull(millisecondClock, "millisecondClock");
    }

    /** Swaps configuration while preserving recent per-IP offense history. */
    public void reconfigure(AntiBotConfig newConfig) {
        this.config = Objects.requireNonNull(newConfig, "newConfig");
    }

    /**
     * Computes and records the effective duration of an auto-block.
     *
     * @param ipKey             normalized IP or IPv6 guard key
     * @param baseDurationSeconds configured auto-block duration; non-positive means permanent
     * @return duration in seconds, never below the requested base duration
     */
    public long durationSeconds(String ipKey, long baseDurationSeconds) {
        AntiBotConfig current = config;
        if (baseDurationSeconds <= 0L || !current.enabled() || !current.escalatingBlocks()) {
            return baseDurationSeconds;
        }
        Objects.requireNonNull(ipKey, "ipKey");
        long now = millisecondClock.getAsLong();
        long memoryMillis = current.blockMemorySeconds() * 1000L;
        StrikeState state = strikes.computeIfAbsent(ipKey, ignored -> new StrikeState());
        synchronized (state) {
            if (state.lastOffenseMillis != Long.MIN_VALUE
                    && now - state.lastOffenseMillis >= memoryMillis) {
                state.strikes = 0;
            }
            state.strikes = Math.min(MAX_STRIKES, state.strikes + 1);
            state.lastOffenseMillis = now;
            if (state.strikes == 1 || current.escalationMultiplier() <= 1.0) {
                return baseDurationSeconds;
            }
            long cap = Math.max(baseDurationSeconds, current.maxBlockSeconds());
            double duration = baseDurationSeconds;
            int doublings = Math.min(state.strikes - 1, MAX_STRIKES - 1);
            for (int i = 0; i < doublings && duration < cap; i++) {
                duration = Math.min((double) cap, duration * current.escalationMultiplier());
            }
            long effective = (long) Math.min((double) cap, Math.ceil(duration));
            return Math.max(baseDurationSeconds, effective);
        }
    }

    /** Forgets the offense history for one guard key, for example after a manual unban. */
    public void forget(String ipKey) {
        if (ipKey != null) {
            strikes.remove(ipKey);
        }
    }

    /** Removes expired strike history; safe to call from the maintenance task. */
    public void maintenance(long nowMillis) {
        long memoryMillis = config.blockMemorySeconds() * 1000L;
        for (Map.Entry<String, StrikeState> entry : strikes.entrySet()) {
            StrikeState state = entry.getValue();
            if (nowMillis - state.lastOffenseMillis >= memoryMillis) {
                strikes.remove(entry.getKey(), state);
            }
        }
    }

    private static final class StrikeState {
        private int strikes;
        private volatile long lastOffenseMillis = Long.MIN_VALUE;
    }
}
