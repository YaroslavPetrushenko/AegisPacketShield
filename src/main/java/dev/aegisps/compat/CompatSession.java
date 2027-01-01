package dev.aegisps.compat;

import dev.aegisps.config.Settings;
import dev.aegisps.guard.BuilderModeTracker;
import dev.aegisps.guard.RateViolationState;
import dev.aegisps.guard.TokenBucket;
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

/** Per-connection state for the PacketEvents compatibility runtime. */
final class CompatSession {
    static final AttributeKey<CompatSession> ATTRIBUTE = AttributeKey.valueOf("aegisps:compat_session");

    private final Channel channel;
    private final String peerIpKey;
    private volatile String ipKey;
    private volatile boolean forwardedAddress;
    private final CompatRuntime.IpState state;
    private final CompatRuntime runtime;
    private final boolean tracked;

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

    CompatSession(Channel channel, String ipKey, CompatRuntime.IpState state, CompatRuntime runtime, boolean tracked) {
        this.channel = channel;
        this.peerIpKey = ipKey;
        this.ipKey = ipKey;
        this.state = state;
        this.runtime = runtime;
        this.tracked = tracked;
    }

    Channel channel() {
        return channel;
    }

    String ipKey() {
        return ipKey;
    }

    String peerIpKey() {
        return peerIpKey;
    }

    boolean forwardedAddress() {
        return forwardedAddress;
    }

    void applyForwardedAddress(String clientKey) {
        if (clientKey != null && !clientKey.isBlank() && !clientKey.equals(ipKey)) {
            this.ipKey = clientKey;
            this.forwardedAddress = true;
        }
    }

    CompatRuntime.IpState state() {
        return state;
    }

    boolean tracked() {
        return tracked;
    }

    UUID playerId() {
        return playerId;
    }

    String playerName() {
        String name = playerName;
        return name == null ? "unknown" : name;
    }

    boolean bypassed() {
        return bypass;
    }

    void bind(Player player, Settings settings) {
        playerId = player.getUniqueId();
        playerName = player.getName();
        refreshBypass(player, settings);
    }

    void refreshBypass(Player player, Settings settings) {
        Settings.PacketGuardConfig packet = settings.packetGuard();
        boolean listed = packet.bypassPlayers().contains(player.getName().toLowerCase(Locale.ROOT));
        boolean permitted = !packet.bypassPermission().isBlank()
                && player.hasPermission(packet.bypassPermission());
        bypass = listed || permitted;
        Settings.BuilderModeConfig builder = packet.builderMode();
        builderAllowed = builder.enabled()
                && !builder.permission().isBlank()
                && player.hasPermission(builder.permission());
        Settings.BedrockProfileConfig bedrock = packet.bedrockProfile();
        boolean bedrockListed = bedrock.players().contains(player.getName().toLowerCase(Locale.ROOT));
        bedrockProfile = bedrock.enabled()
                && (bedrockListed
                || (bedrock.detectFloodgate()
                && BedrockDetector.isBedrock(player.getUniqueId())));
    }

    boolean isClosing() {
        return closing.get();
    }

    boolean beginClosing() {
        boolean first = closing.compareAndSet(false, true);
        if (first) {
            try {
                channel.config().setAutoRead(false);
            } catch (RuntimeException ignored) {
                // channel already closed
            }
        }
        return first;
    }

    void closeNow() {
        beginClosing();
        channel.close();
    }

    void enableDebug(int seconds, int maxPackets) {
        debugUntilNanos = System.nanoTime() + seconds * 1_000_000_000L;
        debugBudget.set(Math.max(0, maxPackets));
    }

    void disableDebug() {
        debugUntilNanos = 0L;
        debugBudget.set(0);
    }

    boolean isDebugging() {
        return System.nanoTime() < debugUntilNanos && debugBudget.get() > 0;
    }

    boolean takeDebugSlot() {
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

    FrameVerdict tryFrame(int bytes, Settings settings, long generation, double rateScale) {
        Budgets current = budgets(settings, generation);
        current.applyAdaptiveScale(settings, rateScale);
        if (bytes > settings.frameGuard().maxFrameBytes()) {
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

    void release() {
        if (released.compareAndSet(false, true)) {
            runtime.releaseSession(this);
        }
    }

    enum FrameVerdict {
        ALLOW,
        TOO_LARGE,
        FRAME_RATE,
        BYTE_RATE
    }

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
            Settings.FrameGuardConfig frame = settings.frameGuard();
            frames = new TokenBucket(frame.framesPerSecond(), frame.frameBurst(), System::nanoTime);
            bytes = new TokenBucket(frame.bytesPerSecond(), frame.byteBurst(), System::nanoTime);
            Settings.BucketSpec total = settings.packetGuard().total();
            packets = new TokenBucket(total.rate(), total.burst(), System::nanoTime);
            Settings.BucketSpec useItem = settings.packetGuard().rateLimits().get("use-item");
            if (useItem == null) {
                useItem = new Settings.BucketSpec(1.0, 1.0);
            }
            double builderScale = settings.packetGuard().builderMode().rateMultiplier();
            builderPlaces = new TokenBucket(
                    useItem.rate() * builderScale,
                    Math.max(1.0, useItem.burst() * builderScale),
                    System::nanoTime
            );
            Map<String, TokenBucket> built = new HashMap<>();
            for (Map.Entry<String, Settings.BucketSpec> entry : settings.packetGuard().rateLimits().entrySet()) {
                Settings.BucketSpec spec = entry.getValue();
                built.put(entry.getKey(), new TokenBucket(spec.rate(), spec.burst(), System::nanoTime));
            }
            limits = Map.copyOf(built);
        }

        /** Reconfigures every per-session bucket when the adaptive scale steps. */
        synchronized void applyAdaptiveScale(Settings settings, double rateScale) {
            if (rateScale == appliedRateScale) {
                return;
            }
            Settings.FrameGuardConfig frame = settings.frameGuard();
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
