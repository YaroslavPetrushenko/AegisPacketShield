package dev.aegisps.guard;

import dev.aegisps.alert.AlertService;
import dev.aegisps.antibot.AdaptiveRateController;
import dev.aegisps.antibot.EscalatingBlockPolicy;
import dev.aegisps.antibot.EscalatingBlockStore;
import dev.aegisps.config.Settings;
import dev.aegisps.config.Settings.AntiBotConfig;
import dev.aegisps.config.Settings.AttackMode;
import dev.aegisps.config.Settings.ConnectionGuardConfig;
import dev.aegisps.config.Settings.FrameGuardConfig;
import dev.aegisps.util.IpUtils;
import dev.aegisps.util.TimeFormat;
import io.netty.channel.Channel;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * Application-layer connection shield. It combines per-IP and global token
 * buckets, persistent IP blocks, automatic temporary blocks for repeat
 * offenders, an overload-triggered attack mode and a manual panic switch.
 *
 * <p>This class does not parse Minecraft packets and does not perform any I/O on
 * the event loop except lock-free counters and in-memory map operations. File
 * persistence is batched in {@link IpBlockStore} and
 * {@link EscalatingBlockStore}.</p>
 */
public final class ConnectionGuard {
    private final IpBlockStore blocks;
    private final GuardMetrics metrics;
    private final AlertService alerts;
    private final LongSupplier nanoClock;
    private final AdaptiveRateController adaptive;
    private final EscalatingBlockPolicy escalation;

    private final ConcurrentHashMap<String, IpState> ipStates = new ConcurrentHashMap<>();
    private final AtomicLong activeConnections = new AtomicLong();
    private final Object attackLock = new Object();
    private final ArrayDeque<Long> handshakeOverloads = new ArrayDeque<>();
    private final ArrayDeque<Long> frameOverloads = new ArrayDeque<>();
    private final AtomicLong lastCleanupNanos = new AtomicLong(Long.MIN_VALUE);

    private volatile Settings settings;
    private volatile long generation;
    private volatile TokenBucket globalHandshakeBucket;
    private volatile TokenBucket globalFrameBucket;
    private volatile long attackUntilNanos = Long.MIN_VALUE;
    private volatile long panicUntilNanos = Long.MIN_VALUE;
    private volatile long lastAttackExtensionNanos = Long.MIN_VALUE;

    public ConnectionGuard(
            Settings settings,
            IpBlockStore blocks,
            EscalatingBlockStore escalationStore,
            GuardMetrics metrics,
            AlertService alerts,
            LongSupplier nanoClock
    ) {
        this.blocks = Objects.requireNonNull(blocks, "blocks");
        this.metrics = Objects.requireNonNull(metrics, "metrics");
        this.alerts = Objects.requireNonNull(alerts, "alerts");
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
        this.adaptive = new AdaptiveRateController(settings.antiBot(), nanoClock);
        this.escalation = new EscalatingBlockPolicy(
                settings.antiBot(), System::currentTimeMillis, escalationStore);
        reload(settings);
    }

    /**
     * Swaps configuration atomically. Existing sessions rebuild their token
     * buckets lazily when they observe the new generation.
     */
    public void reload(Settings newSettings) {
        Objects.requireNonNull(newSettings, "newSettings");
        this.settings = newSettings;
        this.generation = generation + 1L;
        ConnectionGuardConfig connection = newSettings.connectionGuard();
        FrameGuardConfig frames = newSettings.frameGuard();
        this.globalHandshakeBucket = new TokenBucket(
                connection.globalHandshakeRate(), connection.globalHandshakeBurst(), nanoClock);
        this.globalFrameBucket = new TokenBucket(
                frames.globalFramesPerSecond(), frames.globalFrameBurst(), nanoClock);
        adaptive.reconfigure(newSettings.antiBot());
        escalation.reconfigure(newSettings.antiBot());
        blocks.enforceAutomaticLimit(connection.autoBlock().maxEntries(), System.currentTimeMillis());
        synchronized (attackLock) {
            handshakeOverloads.clear();
            frameOverloads.clear();
            lastAttackExtensionNanos = Long.MIN_VALUE;
        }
    }

    public Settings settings() {
        return settings;
    }

    public long generation() {
        return generation;
    }

    public GuardMetrics metrics() {
        return metrics;
    }

    /** Current adaptive multiplier for per-IP and per-session budgets. */
    public double adaptiveScale() {
        return adaptive.scale();
    }

    public boolean isWhitelisted(String ipKey) {
        ConnectionGuardConfig config = settings.connectionGuard();
        return config.whitelist().contains("*") || config.whitelist().contains(ipKey);
    }

    /**
     * Reserves admission for a new TCP channel.
     *
     * @return a session when the connection may proceed, or {@code null} when it
     *         must be closed before any Minecraft pipeline is installed
     */
    public ConnectionSession openSession(Channel channel) {
        Settings snapshot = settings;
        ConnectionGuardConfig config = snapshot.connectionGuard();
        String ipKey = IpUtils.bucketKey(channel.remoteAddress(), config.ipv6PrefixLength());
        long now = nanoClock.getAsLong();

        if (!config.enabled() || config.behindProxy() || ipKey == null) {
            metrics.connectionsAccepted.increment();
            return new ConnectionSession(channel, ipKey == null ? "unknown" : ipKey, false, null, this, metrics);
        }

        long nowMillis = System.currentTimeMillis();
        if (blocks.isBlocked(ipKey, nowMillis)) {
            reject(metrics.rejectedBlockedIp);
            return null;
        }
        if (config.whitelist().contains("*") || config.whitelist().contains(ipKey)) {
            metrics.connectionsAccepted.increment();
            return new ConnectionSession(channel, ipKey, false, null, this, metrics);
        }
        if (isPanicActiveAt(now)) {
            reject(metrics.rejectedAttack);
            return null;
        }
        AttackMode attackMode = snapshot.attackMode();
        if (attackMode.enabled() && attackMode.rejectNewConnections() && now < attackUntilNanos) {
            reject(metrics.rejectedAttack);
            return null;
        }
        if (config.maxConnections() > 0 && activeConnections.get() >= config.maxConnections()) {
            reject(metrics.rejectedCapacity);
            return null;
        }

        IpState state = ipState(ipKey, config, now);
        if (state == null) {
            reject(metrics.rejectedCapacity);
            return null;
        }
        SlotResult slotResult = state.tryAcquire(config, generation, now, adaptive.scale());
        if (slotResult != SlotResult.ACQUIRED) {
            reject(metrics.rejectedRateLimit);
            boolean thresholdReached = state.recordViolation(config, now);
            if (thresholdReached && config.autoBlock().enabled()) {
                autoBlockIp(ipKey, "connection limit exceeded", config.autoBlock().durationSeconds());
            }
            return null;
        }
        if (!globalHandshakeBucket.tryAcquire()) {
            state.releaseSlot();
            reject(metrics.rejectedAttack);
            recordOverload(true, now);
            return null;
        }
        long active = activeConnections.incrementAndGet();
        if (config.maxConnections() > 0 && active > config.maxConnections()) {
            activeConnections.decrementAndGet();
            state.releaseSlot();
            reject(metrics.rejectedCapacity);
            return null;
        }
        metrics.connectionsAccepted.increment();
        return new ConnectionSession(channel, ipKey, true, state, this, metrics);
    }

    private void reject(java.util.concurrent.atomic.LongAdder reasonCounter) {
        metrics.connectionsRejected.increment();
        reasonCounter.increment();
    }

    private IpState ipState(String ipKey, ConnectionGuardConfig config, long now) {
        IpState existing = ipStates.get(ipKey);
        if (existing != null) {
            return existing;
        }
        if (ipStates.size() >= config.maxTrackedIps()) {
            cleanupIdleForCapacity(now, config);
            if (ipStates.size() >= config.maxTrackedIps()) {
                return null;
            }
        }
        IpState fresh = new IpState(nanoClock);
        IpState raced = ipStates.putIfAbsent(ipKey, fresh);
        return raced != null ? raced : fresh;
    }

    private void cleanupIdleForCapacity(long now, ConnectionGuardConfig config) {
        long previous = lastCleanupNanos.get();
        if (previous != Long.MIN_VALUE && now - previous < 1_000_000_000L) {
            return;
        }
        if (!lastCleanupNanos.compareAndSet(previous, now)) {
            return;
        }
        long retentionNanos = Math.max(30L, config.autoBlock().windowSeconds() * 2L) * 1_000_000_000L;
        ipStates.entrySet().removeIf(entry -> entry.getValue().isIdle(now, retentionNanos));
    }

    /**
     * Releases the per-IP slot of a session that was admitted by this guard.
     */
    void releaseSession(ConnectionSession session) {
        if (session.ipTracked() && session.state() != null) {
            session.state().releaseSlot();
            activeConnections.decrementAndGet();
        }
    }

    /**
     * Records a handshake rejection caused by the global bucket. This may switch
     * on attack mode for new connections.
     */
    public void recordGlobalHandshakeReject() {
        recordOverload(true, nanoClock.getAsLong());
    }

    /** Tries to consume one slot from the server-wide frame budget. */
    public boolean tryAcquireGlobalFrame() {
        return globalFrameBucket.tryAcquire();
    }

    /** Records one frame dropped by the global frame budget. */
    public void recordGlobalFrameDrop() {
        metrics.globalFrameDrops.increment();
        recordOverload(false, nanoClock.getAsLong());
    }

    private void recordOverload(boolean handshake, long now) {
        if (adaptive.recordOverload(handshake)) {
            metrics.adaptiveTightenings.increment();
            Settings currentSettings = settings;
            AntiBotConfig bot = currentSettings.antiBot();
            alerts.alert("adaptive", currentSettings.alertCooldownSeconds(), "alert-adaptive",
                    "scale", Integer.toString((int) Math.round(bot.minRateScale() * 100.0)),
                    "recovery", Integer.toString(bot.recoverySeconds()));
        }
        if (!settings.attackMode().enabled()) {
            return;
        }
        synchronized (attackLock) {
            Settings current = settings;
            AttackMode mode = current.attackMode();
            if (!mode.enabled()) {
                return;
            }
            long windowNanos = mode.windowSeconds() * 1_000_000_000L;
            pruneQueue(handshakeOverloads, now, windowNanos);
            pruneQueue(frameOverloads, now, windowNanos);

            ArrayDeque<Long> queue = handshake ? handshakeOverloads : frameOverloads;
            int threshold = handshake ? mode.activationThreshold() : mode.frameDropThreshold();
            queue.addLast(now);
            long cap = Math.max(16L, threshold * 2L);
            while (queue.size() > cap) {
                queue.removeFirst();
            }

            if (now >= attackUntilNanos) {
                boolean handshakeTriggered = handshakeOverloads.size() >= mode.activationThreshold();
                boolean frameTriggered = frameOverloads.size() >= mode.frameDropThreshold();
                if (handshakeTriggered || frameTriggered) {
                    attackUntilNanos = now + mode.durationSeconds() * 1_000_000_000L;
                    lastAttackExtensionNanos = now;
                    metrics.attackStarts.increment();
                    String reason = frameTriggered ? "global frame limit" : "global connection limit";
                    alerts.alert("attack", current.alertCooldownSeconds(), "alert-attack",
                            "reason", reason,
                            "duration", Integer.toString(mode.durationSeconds()));
                }
            } else if (lastAttackExtensionNanos == Long.MIN_VALUE
                    || now - lastAttackExtensionNanos >= 1_000_000_000L) {
                attackUntilNanos = Math.max(attackUntilNanos, now + mode.durationSeconds() * 1_000_000_000L);
                lastAttackExtensionNanos = now;
            }
        }
    }

    private static void pruneQueue(ArrayDeque<Long> queue, long now, long windowNanos) {
        while (!queue.isEmpty() && now - queue.peekFirst() > windowNanos) {
            queue.removeFirst();
        }
    }

    public boolean isUnderAttack() {
        return settings.attackMode().enabled() && nanoClock.getAsLong() < attackUntilNanos;
    }

    public long attackRemainingSeconds() {
        if (!isUnderAttack()) {
            return 0L;
        }
        return remainingSeconds(nanoClock.getAsLong(), attackUntilNanos);
    }

    public boolean isPanicActive() {
        return isPanicActiveAt(nanoClock.getAsLong());
    }

    private boolean isPanicActiveAt(long now) {
        return now < panicUntilNanos;
    }

    public long panicRemainingSeconds() {
        long now = nanoClock.getAsLong();
        return now < panicUntilNanos ? remainingSeconds(now, panicUntilNanos) : 0L;
    }

    public void startPanic(int seconds) {
        panicUntilNanos = nanoClock.getAsLong() + seconds * 1_000_000_000L;
    }

    public void stopPanic() {
        panicUntilNanos = Long.MIN_VALUE;
    }

    /** Manually clears the automatic attack mode and its overload history. */
    public void resetAttackMode() {
        synchronized (attackLock) {
            attackUntilNanos = Long.MIN_VALUE;
            lastAttackExtensionNanos = Long.MIN_VALUE;
            handshakeOverloads.clear();
            frameOverloads.clear();
        }
        adaptive.reset();
    }

    private static long remainingSeconds(long now, long until) {
        return Math.max(0L, (until - now + 999_999_999L) / 1_000_000_000L);
    }

    /**
     * Blocks an IP for a limited time and emits a rate-limited staff alert.
     *
     * @return true when the block is newly active
     */
    public boolean autoBlockIp(String ipKey, String reason, long durationSeconds) {
        long nowMillis = System.currentTimeMillis();
        if (blocks.isBlocked(ipKey, nowMillis)) {
            return false;
        }
        long effectiveSeconds = escalation.durationSeconds(ipKey, durationSeconds);
        long expiresAt = effectiveSeconds > 0L ? nowMillis + effectiveSeconds * 1000L : 0L;
        boolean newlyBlocked = blocks.block(ipKey, expiresAt, reason, nowMillis, true);
        if (newlyBlocked) {
            blocks.enforceAutomaticLimit(settings.connectionGuard().autoBlock().maxEntries(), nowMillis);
            metrics.autoBlocks.increment();
            if (effectiveSeconds > durationSeconds) {
                metrics.escalatedBlocks.increment();
            }
            alerts.alert("ip-ban", settings.alertCooldownSeconds(), "alert-ipban",
                    "ip", ipKey,
                    "reason", reason,
                    "duration", effectiveSeconds > 0L ? TimeFormat.humanSeconds(effectiveSeconds) : "permanent");
        }
        return newlyBlocked;
    }

    /** Removes a block and forgets repeat-offense history for manual/API unbans. */
    public boolean unblockIp(String ipKey) {
        boolean removed = blocks.unblock(ipKey);
        escalation.forget(ipKey);
        return removed;
    }

    /** Periodic memory and disk maintenance; safe to call asynchronously. */
    public void maintenance() {
        long now = nanoClock.getAsLong();
        ConnectionGuardConfig config = settings.connectionGuard();
        long retentionNanos = Math.max(300L, config.autoBlock().windowSeconds() * 4L) * 1_000_000_000L;
        ipStates.entrySet().removeIf(entry -> entry.getValue().isIdle(now, retentionNanos));
        long nowMillis = System.currentTimeMillis();
        escalation.maintenance(nowMillis);
        blocks.enforceAutomaticLimit(config.autoBlock().maxEntries(), nowMillis);
        blocks.saveIfDirty();
    }

    public void flush() {
        blocks.saveIfDirty();
        escalation.flush();
    }

    public List<EscalatingBlockPolicy.StrikeEntry> strikeEntries() {
        return escalation.snapshot(System.currentTimeMillis());
    }

    public int trackedStrikeEntries() {
        return escalation.trackedKeys();
    }

    public long strikeEvictions() {
        return escalation.evictions();
    }

    /** Clears all strike history without changing the IP blocklist. */
    public int clearStrikeHistory() {
        return escalation.clear();
    }

    /** Clears one guard key's strike history without changing the IP blocklist. */
    public boolean clearStrikeHistory(String ipKey) {
        return escalation.forget(ipKey);
    }

    public int maxStrikeEntries() {
        return settings.antiBot().maxStrikeEntries();
    }

    public int activeConnections() {
        return (int) Math.min(Integer.MAX_VALUE, activeConnections.get());
    }

    public int trackedIpStates() {
        return ipStates.size();
    }

    public int blockedIpCount() {
        return blocks.count(System.currentTimeMillis());
    }

    enum SlotResult {
        ACQUIRED,
        MAX_CONNECTIONS,
        RATE_LIMITED
    }

    static final class IpState {
        private final LongSupplier nanoClock;
        private int active;
        private long lastSeenNanos = Long.MIN_VALUE;
        private TokenBucket handshakeBucket;
        private long bucketGeneration = Long.MIN_VALUE;
        private double appliedRateScale = Double.NaN;
        private int violations;
        private long violationWindowStartNanos = Long.MIN_VALUE;

        IpState(LongSupplier nanoClock) {
            this.nanoClock = nanoClock;
        }

        synchronized SlotResult tryAcquire(ConnectionGuardConfig config, long generation, long now,
                                           double rateScale) {
            lastSeenNanos = now;
            ensureBucket(config, generation, rateScale);
            if (config.maxConnectionsPerIp() > 0 && active >= config.maxConnectionsPerIp()) {
                return SlotResult.MAX_CONNECTIONS;
            }
            if (!handshakeBucket.tryAcquire()) {
                return SlotResult.RATE_LIMITED;
            }
            active++;
            return SlotResult.ACQUIRED;
        }

        synchronized void releaseSlot() {
            if (active > 0) {
                active--;
            }
        }

        synchronized boolean recordViolation(ConnectionGuardConfig config, long now) {
            long windowNanos = config.autoBlock().windowSeconds() * 1_000_000_000L;
            if (violationWindowStartNanos == Long.MIN_VALUE || now - violationWindowStartNanos > windowNanos) {
                violationWindowStartNanos = now;
                violations = 0;
            }
            violations++;
            if (violations >= config.autoBlock().violations()) {
                violations = 0;
                violationWindowStartNanos = now;
                return true;
            }
            return false;
        }

        synchronized boolean isIdle(long now, long retentionNanos) {
            return active == 0 && (lastSeenNanos == Long.MIN_VALUE || now - lastSeenNanos > retentionNanos);
        }

        private void ensureBucket(ConnectionGuardConfig config, long generation, double rateScale) {
            if (handshakeBucket == null || bucketGeneration != generation) {
                handshakeBucket = new TokenBucket(
                        config.handshakeRatePerIp() * rateScale,
                        Math.max(1.0, config.handshakeBurstPerIp() * rateScale), nanoClock);
                bucketGeneration = generation;
                appliedRateScale = rateScale;
            } else if (rateScale != appliedRateScale) {
                handshakeBucket.reconfigure(
                        config.handshakeRatePerIp() * rateScale,
                        Math.max(1.0, config.handshakeBurstPerIp() * rateScale));
                appliedRateScale = rateScale;
            }
        }
    }
}
