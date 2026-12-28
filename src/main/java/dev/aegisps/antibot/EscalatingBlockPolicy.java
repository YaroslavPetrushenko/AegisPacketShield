package dev.aegisps.antibot;

import dev.aegisps.config.Settings.AntiBotConfig;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.LongSupplier;

/**
 * Escalation for repeated automatic IP blocks. The first auto-block uses the
 * configured base duration; each further offense from the same guard key inside
 * the memory window multiplies it, up to the configured cap. A manual unban or a
 * quiet memory window forgets the history. History can be persisted through
 * {@link EscalatingBlockStore} and is written only from maintenance/shutdown.
 */
public final class EscalatingBlockPolicy {
    private static final int MAX_STRIKES = 31;

    private final LongSupplier millisecondClock;
    private final ConcurrentHashMap<String, StrikeState> strikes = new ConcurrentHashMap<>();
    private final EscalatingBlockStore store;
    private final AtomicBoolean dirty = new AtomicBoolean();
    private final LongAdder evictions = new LongAdder();
    private volatile AntiBotConfig config;

    public EscalatingBlockPolicy(AntiBotConfig config, LongSupplier millisecondClock) {
        this(config, millisecondClock, null);
    }

    public EscalatingBlockPolicy(
            AntiBotConfig config,
            LongSupplier millisecondClock,
            EscalatingBlockStore store
    ) {
        this.config = Objects.requireNonNull(config, "config");
        this.millisecondClock = Objects.requireNonNull(millisecondClock, "millisecondClock");
        this.store = store;
        if (store != null) {
            restore(store.load());
        }
    }

    /** Swaps configuration while preserving recent per-IP offense history. */
    public void reconfigure(AntiBotConfig newConfig) {
        this.config = Objects.requireNonNull(newConfig, "newConfig");
        trimToLimit(newConfig.maxStrikeEntries());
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
        long effective = baseDurationSeconds;
        synchronized (state) {
            if (state.lastOffenseMillis != Long.MIN_VALUE
                    && now - state.lastOffenseMillis >= memoryMillis) {
                state.strikes = 0;
            }
            state.strikes = Math.min(MAX_STRIKES, state.strikes + 1);
            state.lastOffenseMillis = now;
            dirty.set(true);
            if (state.strikes > 1 && current.escalationMultiplier() > 1.0) {
                long cap = Math.max(baseDurationSeconds, current.maxBlockSeconds());
                double duration = baseDurationSeconds;
                int doublings = Math.min(state.strikes - 1, MAX_STRIKES - 1);
                for (int i = 0; i < doublings && duration < cap; i++) {
                    duration = Math.min((double) cap, duration * current.escalationMultiplier());
                }
                long candidate = (long) Math.min((double) cap, Math.ceil(duration));
                effective = Math.max(baseDurationSeconds, candidate);
            }
        }
        trimToLimit(current.maxStrikeEntries());
        return effective;
    }

    /** Forgets one guard key's offense history, for example after a manual unban. */
    public boolean forget(String ipKey) {
        if (ipKey != null && strikes.remove(ipKey) != null) {
            dirty.set(true);
            return true;
        }
        return false;
    }

    /** Clears all offense history without changing any active IP blocks. */
    public int clear() {
        int removed = 0;
        for (String key : strikes.keySet()) {
            if (strikes.remove(key) != null) {
                removed++;
            }
        }
        if (removed > 0) {
            dirty.set(true);
        }
        return removed;
    }

    /** Removes expired strike history; safe to call from the maintenance task. */
    public void maintenance(long nowMillis) {
        long memoryMillis = config.blockMemorySeconds() * 1000L;
        boolean changed = false;
        for (Map.Entry<String, StrikeState> entry : strikes.entrySet()) {
            StrikeState state = entry.getValue();
            if (nowMillis - state.lastOffenseMillis >= memoryMillis) {
                changed |= strikes.remove(entry.getKey(), state);
            }
        }
        if (changed) {
            dirty.set(true);
        }
        trimToLimit(config.maxStrikeEntries());
        saveIfDirty(nowMillis);
    }

    /** Persists recent strike history, normally called from shutdown. */
    public void flush() {
        saveIfDirty(millisecondClock.getAsLong());
    }

    private void restore(Map<String, EscalatingBlockStore.SavedStrike> saved) {
        if (saved.isEmpty()) {
            return;
        }
        long now = millisecondClock.getAsLong();
        long memoryMillis = config.blockMemorySeconds() * 1000L;
        int restored = 0;
        for (EscalatingBlockStore.SavedStrike entry : saved.values()) {
            if (entry.strikes() < 1 || entry.strikes() > MAX_STRIKES
                    || entry.lastOffenseMillis() <= 0L
                    || now - entry.lastOffenseMillis() >= memoryMillis) {
                continue;
            }
            StrikeState state = new StrikeState();
            state.strikes = entry.strikes();
            state.lastOffenseMillis = entry.lastOffenseMillis();
            strikes.put(entry.ipKey(), state);
            restored++;
        }
        if (restored != saved.size()) {
            dirty.set(true);
        }
        trimToLimit(config.maxStrikeEntries());
    }

    public int trackedKeys() {
        return strikes.size();
    }

    /** Number of entries evicted by the configured cap since this policy was created. */
    public long evictions() {
        return evictions.sum();
    }

    /**
     * Returns a deterministic snapshot of unexpired strike entries, ordered by
     * strike count (highest first) and then last-offense time (newest first).
     */
    public List<StrikeEntry> snapshot(long nowMillis) {
        long memoryMillis = config.blockMemorySeconds() * 1000L;
        List<StrikeEntry> entries = new ArrayList<>();
        for (Map.Entry<String, StrikeState> entry : strikes.entrySet()) {
            StrikeState state = entry.getValue();
            synchronized (state) {
                if (state.lastOffenseMillis == Long.MIN_VALUE
                        || nowMillis - state.lastOffenseMillis >= memoryMillis) {
                    continue;
                }
                entries.add(new StrikeEntry(entry.getKey(), state.strikes, state.lastOffenseMillis));
            }
        }
        entries.sort(Comparator.comparingInt(StrikeEntry::strikes).reversed()
                .thenComparing(Comparator.comparingLong(StrikeEntry::lastOffenseMillis).reversed()));
        return List.copyOf(entries);
    }

    private void trimToLimit(int limit) {
        int size = strikes.size();
        if (limit < 1 || size <= limit) {
            return;
        }
        int target = Math.max(0, limit - Math.max(1, limit / 10));
        int remaining = size - target;
        List<Map.Entry<String, StrikeState>> ordered = new ArrayList<>(strikes.entrySet());
        ordered.sort(Comparator.comparingLong(entry -> entry.getValue().lastOffenseMillis));
        for (Map.Entry<String, StrikeState> entry : ordered) {
            if (remaining <= 0) {
                break;
            }
            StrikeState state = entry.getValue();
            synchronized (state) {
                if (strikes.remove(entry.getKey(), state)) {
                    remaining--;
                    dirty.set(true);
                    evictions.increment();
                }
            }
        }
    }

    private void saveIfDirty(long nowMillis) {
        if (store == null || !dirty.getAndSet(false)) {
            return;
        }
        long memoryMillis = config.blockMemorySeconds() * 1000L;
        List<EscalatingBlockStore.SavedStrike> snapshot = new ArrayList<>();
        for (Map.Entry<String, StrikeState> entry : strikes.entrySet()) {
            StrikeState state = entry.getValue();
            synchronized (state) {
                if (state.lastOffenseMillis == Long.MIN_VALUE
                        || nowMillis - state.lastOffenseMillis >= memoryMillis) {
                    continue;
                }
                snapshot.add(new EscalatingBlockStore.SavedStrike(
                        entry.getKey(), state.strikes, state.lastOffenseMillis));
            }
        }
        if (!store.save(snapshot)) {
            dirty.set(true);
        }
    }

    private static final class StrikeState {
        private int strikes;
        private volatile long lastOffenseMillis = Long.MIN_VALUE;
    }

    public record StrikeEntry(String ipKey, int strikes, long lastOffenseMillis) {
    }
}
