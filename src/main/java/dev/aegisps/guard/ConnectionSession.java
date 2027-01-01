package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import dev.aegisps.config.Settings.FrameGuardConfig;
import dev.aegisps.util.BedrockDetector;
import io.netty.channel.Channel;
import io.netty.util.AttributeKey;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Per-connection state shared by the frame and packet handlers. One instance is
 * attached to the Netty channel via a channel attribute.
 */
public final class ConnectionSession {
    public static final AttributeKey<ConnectionSession> ATTRIBUTE =
            AttributeKey.valueOf("aegisps:session");

    private final Channel channel;
    private final String peerIpKey;
    private volatile String ipKey;
    private volatile boolean forwardedAddress;
    private final boolean ipTracked;
    private final ConnectionGuard.IpState state;
    private final ConnectionGuard guard;

    private final AtomicBoolean closing = new AtomicBoolean();
    private final AtomicBoolean released = new AtomicBoolean();

    private volatile UUID playerId;
    private volatile String playerName;
    private volatile boolean bypass;
    private volatile boolean builderAllowed;
    private volatile boolean bedrockProfile;

    private volatile long debugUntilNanos;
    private final AtomicInteger debugBudget = new AtomicInteger();

    private volatile Budgets budgets;
    private final Object budgetLock = new Object();
    private final RateViolationState rateViolationState = new RateViolationState();
    private final BuilderModeTracker builderMode = new BuilderModeTracker();

    ConnectionSession(
            Channel channel,
            String ipKey,
            boolean ipTracked,
            ConnectionGuard.IpState state,
            ConnectionGuard guard,
            GuardMetrics metrics
    ) {
        this.channel = channel;
        this.peerIpKey = ipKey;
        this.ipKey = ipKey;
        this.ipTracked = ipTracked;
        this.state = state;
        this.guard = guard;
    }

    public Channel channel() {
        return channel;
    }

    public String ipKey() {
        return ipKey;
    }

    /** TCP peer key, which is the proxy address for a proxied session. */
    public String peerIpKey() {
        return peerIpKey;
    }

    /** True when {@link #ipKey()} was replaced with a server-forwarded client address. */
    public boolean forwardedAddress() {
        return forwardedAddress;
    }

    /**
     * Rebinds this session to a forwarded client address. Called once during
     * login binding; the pre-login peer key remains available for diagnostics.
     */
    void applyForwardedAddress(String clientKey) {
        if (clientKey != null && !clientKey.isBlank() && !clientKey.equals(ipKey)) {
            this.ipKey = clientKey;
            this.forwardedAddress = true;
        }
    }

    public boolean ipTracked() {
        return ipTracked;
    }

    ConnectionGuard.IpState state() {
        return state;
    }

    public UUID playerId() {
        return playerId;
    }

    public String playerName() {
        String name = playerName;
        return name == null ? "unknown" : name;
    }

    public boolean bypassed() {
        return bypass;
    }

    /** Called on the main thread from PlayerJoinEvent. */
    public void bind(Player player, Settings settings) {
        this.playerId = player.getUniqueId();
        this.playerName = player.getName();
        refreshBypass(player, settings);
    }

    public void refreshBypass(Player player, Settings settings) {
        Settings.PacketGuardConfig packet = settings.packetGuard();
        boolean listed = packet.bypassPlayers().contains(player.getName().toLowerCase(Locale.ROOT));
        boolean permitted = !packet.bypassPermission().isBlank()
                && player.hasPermission(packet.bypassPermission());
        this.bypass = listed || permitted;
        Settings.BuilderModeConfig builder = packet.builderMode();
        this.builderAllowed = builder.enabled()
                && !builder.permission().isBlank()
                && player.hasPermission(builder.permission());
        Settings.BedrockProfileConfig bedrock = packet.bedrockProfile();
        boolean bedrockListed = bedrock.players().contains(player.getName().toLowerCase(Locale.ROOT));
        this.bedrockProfile = bedrock.enabled()
                && (bedrockListed
                || (bedrock.detectFloodgate()
                && BedrockDetector.isBedrock(player.getUniqueId())));
    }

    public boolean isClosing() {
        return closing.get();
    }

    /** Marks the session as failing and stops further reads without closing yet. */
    public boolean beginClosing() {
        boolean first = closing.compareAndSet(false, true);
        if (first) {
            channel.config().setAutoRead(false);
        }
        return first;
    }

    public void closeNow() {
        beginClosing();
        channel.close();
    }

    public void enableDebug(int seconds, int maxPackets) {
        debugUntilNanos = System.nanoTime() + seconds * 1_000_000_000L;
        debugBudget.set(Math.max(0, maxPackets));
    }

    public void disableDebug() {
        debugUntilNanos = 0L;
        debugBudget.set(0);
    }

    public boolean isDebugging() {
        return System.nanoTime() < debugUntilNanos && debugBudget.get() > 0;
    }

    public boolean takeDebugSlot() {
        int previous = debugBudget.getAndUpdate(value -> value > 0 ? value - 1 : 0);
        return previous > 0;
    }

    RateViolationState.Decision recordRateViolation(
            String family,
            Settings.RateFamilyPolicy policy,
            boolean vlEnabled,
            long nowNanos
    ) {
        return rateViolationState.record(family, policy, vlEnabled, nowNanos);
    }

    boolean recordBuilderPlacement(Settings settings, long nowNanos) {
        return builderMode.recordPlacement(
                builderAllowed, settings.packetGuard().builderMode(), nowNanos);
    }

    boolean builderActive(Settings settings, long nowNanos) {
        return builderMode.isActive(
                builderAllowed, settings.packetGuard().builderMode(), nowNanos);
    }

    boolean isBedrockProfile() {
        return bedrockProfile;
    }

    double bedrockMultiplier(Settings settings) {
        Settings.BedrockProfileConfig profile = settings.packetGuard().bedrockProfile();
        return bedrockProfile && profile.enabled() ? profile.rateMultiplier() : 1.0;
    }

    /**
     * Checks per-frame limits. The global bucket lives in ConnectionGuard.
     */
    FrameVerdict tryFrame(int bytes, Settings settings, long generation, double rateScale) {
        Budgets current = budgets(settings, generation);
        current.applyAdaptiveScale(settings, rateScale);
        FrameGuardConfig frameGuard = settings.frameGuard();
        if (bytes > frameGuard.maxFrameBytes()) {
            return FrameVerdict.TOO_LARGE;
        }
        Settings.RateViolationConfig violation = settings.packetGuard().rateViolation();
        Settings.RateFamilyPolicy framePolicy = violation.familyPolicies().get("frame-rate");
        if ((framePolicy == null || framePolicy.enabled()) && !current.frames.tryAcquire()) {
            return FrameVerdict.FRAME_RATE;
        }
        Settings.RateFamilyPolicy bytePolicy = violation.familyPolicies().get("frame-bytes");
        if ((bytePolicy == null || bytePolicy.enabled())
                && !current.bytes.tryAcquire(Math.max(1, bytes))) {
            return FrameVerdict.BYTE_RATE;
        }
        if (!guard.tryAcquireGlobalFrame()) {
            return FrameVerdict.GLOBAL_RATE;
        }
        return FrameVerdict.ALLOW;
    }

    Budgets budgets(Settings settings, long generation) {
        Budgets current = budgets;
        if (current == null || current.generation != generation) {
            synchronized (budgetLock) {
                current = budgets;
                if (current == null || current.generation != generation) {
                    current = new Budgets(generation, settings);
                    budgets = current;
                }
            }
        }
        return current;
    }

    /** Called exactly once when the channel closes. */
    void release() {
        if (released.compareAndSet(false, true)) {
            guard.releaseSession(this);
        }
    }

    public enum FrameVerdict {
        ALLOW,
        TOO_LARGE,
        FRAME_RATE,
        BYTE_RATE,
        GLOBAL_RATE
    }

    /**
     * Token buckets for one configuration generation. Rebuilt lazily after
     * /aps reload so new limits apply to existing sessions too.
     */
    static final class Budgets {
        final long generation;
        final TokenBucket frames;
        final TokenBucket bytes;
        final TokenBucket packets;
        final TokenBucket builderPlaces;
        final Map<String, TokenBucket> limits;
        private double appliedRateScale = 1.0;

        Budgets(long generation, Settings settings) {
            this.generation = generation;
            FrameGuardConfig frame = settings.frameGuard();
            this.frames = new TokenBucket(frame.framesPerSecond(), frame.frameBurst(), System::nanoTime);
            this.bytes = new TokenBucket(frame.bytesPerSecond(), frame.byteBurst(), System::nanoTime);
            Settings.BucketSpec total = settings.packetGuard().total();
            this.packets = new TokenBucket(total.rate(), total.burst(), System::nanoTime);
            Settings.BucketSpec useItem = settings.packetGuard().rateLimits().get("use-item");
            if (useItem == null) {
                useItem = new Settings.BucketSpec(1.0, 1.0);
            }
            double builderScale = settings.packetGuard().builderMode().rateMultiplier();
            this.builderPlaces = new TokenBucket(
                    useItem.rate() * builderScale,
                    Math.max(1.0, useItem.burst() * builderScale),
                    System::nanoTime
            );
            Map<String, TokenBucket> built = new HashMap<>();
            for (Map.Entry<String, Settings.BucketSpec> entry : settings.packetGuard().rateLimits().entrySet()) {
                Settings.BucketSpec spec = entry.getValue();
                built.put(entry.getKey(), new TokenBucket(spec.rate(), spec.burst(), System::nanoTime));
            }
            this.limits = Map.copyOf(built);
        }

        /** Reconfigures every per-session bucket when the adaptive scale steps. */
        synchronized void applyAdaptiveScale(Settings settings, double rateScale) {
            if (rateScale == appliedRateScale) {
                return;
            }
            FrameGuardConfig frame = settings.frameGuard();
            frames.reconfigure(frame.framesPerSecond() * rateScale,
                    Math.max(1.0, frame.frameBurst() * rateScale));
            bytes.reconfigure(frame.bytesPerSecond() * rateScale,
                    Math.max(1.0, frame.byteBurst() * rateScale));
            Settings.BucketSpec total = settings.packetGuard().total();
            packets.reconfigure(total.rate() * rateScale,
                    Math.max(1.0, total.burst() * rateScale));
            Settings.BucketSpec useItem = settings.packetGuard().rateLimits().get("use-item");
            if (useItem != null) {
                double builderScale = rateScale
                        * settings.packetGuard().builderMode().rateMultiplier();
                builderPlaces.reconfigure(useItem.rate() * builderScale,
                        Math.max(1.0, useItem.burst() * builderScale));
            }
            for (Map.Entry<String, TokenBucket> entry : limits.entrySet()) {
                Settings.BucketSpec spec = settings.packetGuard().rateLimits().get(entry.getKey());
                if (spec != null) {
                    entry.getValue().reconfigure(spec.rate() * rateScale,
                            Math.max(1.0, spec.burst() * rateScale));
                }
            }
            appliedRateScale = rateScale;
        }
    }
}
