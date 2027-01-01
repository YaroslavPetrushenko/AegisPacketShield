package dev.aegisps;

import dev.aegisps.api.AegisMetrics;
import dev.aegisps.api.AegisPacketShieldApi;
import dev.aegisps.api.AntiBotStatus;
import dev.aegisps.api.ProxyStatus;
import dev.aegisps.api.BlockedIp;
import dev.aegisps.api.BlocklistStatus;
import dev.aegisps.api.BedrockStatus;
import dev.aegisps.api.BuilderStatus;
import dev.aegisps.api.StrikeInfo;
import dev.aegisps.api.StrikeStatus;
import dev.aegisps.api.ViolationRecord;
import dev.aegisps.antibot.EscalatingBlockPolicy;
import dev.aegisps.guard.GuardMetrics;
import dev.aegisps.guard.IpBlockStore;
import dev.aegisps.util.IpUtils;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Implementation of the public service API, bound to the active runtime handle. */
final class AegisApiImpl implements AegisPacketShieldApi {
    private final AegisPacketShieldPlugin plugin;

    AegisApiImpl(AegisPacketShieldPlugin plugin) {
        this.plugin = plugin;
    }

    private RuntimeHandle runtime() {
        return plugin.currentRuntime();
    }

    @Override
    public String runtimeMode() {
        RuntimeHandle runtime = runtime();
        return runtime == null ? "inactive" : runtime.modeName();
    }

    @Override
    public boolean isActive() {
        RuntimeHandle runtime = runtime();
        return runtime != null && runtime.isActive();
    }

    @Override
    public AegisMetrics metrics() {
        RuntimeHandle runtime = runtime();
        if (runtime == null) {
            return AegisMetrics.empty();
        }
        GuardMetrics source = runtime.metrics();
        return new AegisMetrics(
                source.connectionsAccepted.sum(),
                source.connectionsRejected.sum(),
                source.rejectedBlockedIp.sum(),
                source.rejectedRateLimit.sum(),
                source.rejectedAttack.sum(),
                source.rejectedCapacity.sum(),
                source.autoBlocks.sum(),
                source.framesTotal.sum(),
                source.frameBytesTotal.sum(),
                source.frameViolations.sum(),
                source.oversizeFrames.sum(),
                source.globalFrameDrops.sum(),
                source.packetsTotal.sum(),
                source.packetRateViolations.sum(),
                source.payloadViolations.sum(),
                source.itemViolations.sum(),
                source.itemDecodeDenials.sum(),
                source.attackStarts.sum()
        );
    }

    @Override
    public List<ViolationRecord> recentViolations(int limit) {
        RuntimeHandle runtime = runtime();
        return runtime == null ? List.of() : runtime.recentViolations(limit);
    }

    @Override
    public List<BlockedIp> blockedIps() {
        RuntimeHandle runtime = runtime();
        if (runtime == null) {
            return List.of();
        }
        List<BlockedIp> result = new ArrayList<>();
        for (IpBlockStore.BlockEntry entry : runtime.blockedIps()) {
            result.add(new BlockedIp(
                    entry.ip(),
                    entry.reason(),
                    Instant.ofEpochMilli(entry.createdAtMillis()),
                    entry.permanent() ? null : Instant.ofEpochMilli(entry.expiresAtMillis())
            ));
        }
        return List.copyOf(result);
    }

    @Override
    public boolean isBlocked(String ipOrGuardKey) {
        RuntimeHandle runtime = runtime();
        String key = normalize(runtime, ipOrGuardKey);
        return key != null && runtime.isBlocked(key);
    }

    @Override
    public BlocklistStatus blocklistStatus() {
        RuntimeHandle runtime = runtime();
        return runtime == null ? BlocklistStatus.inactive() : runtime.blocklistStatus();
    }

    @Override
    public boolean blockIp(String ipOrGuardKey, Duration duration, String reason) {
        RuntimeHandle runtime = runtime();
        if (runtime == null || !runtime.isActive()) {
            return false;
        }
        String key = normalize(runtime, ipOrGuardKey);
        if (key == null) {
            return false;
        }
        long expiresAtMillis;
        if (duration == null || duration.isZero() || duration.isNegative()) {
            expiresAtMillis = 0L;
        } else {
            long now = System.currentTimeMillis();
            long millis;
            try {
                millis = duration.toMillis();
            } catch (ArithmeticException overflow) {
                millis = Long.MAX_VALUE;
            }
            expiresAtMillis = millis > Long.MAX_VALUE - now ? Long.MAX_VALUE : now + millis;
        }
        String resolvedReason = reason == null || reason.isBlank() ? "Blocked via API" : reason.trim();
        if (resolvedReason.length() > 256) {
            resolvedReason = resolvedReason.substring(0, 256);
        }
        runtime.blockIp(key, expiresAtMillis, resolvedReason);
        runtime.flushState();
        return true;
    }

    @Override
    public boolean unblockIp(String ipOrGuardKey) {
        RuntimeHandle runtime = runtime();
        String key = normalize(runtime, ipOrGuardKey);
        if (key == null) {
            return false;
        }
        boolean removed = runtime.unblockIp(key);
        runtime.flushState();
        return removed;
    }

    @Override
    public AntiBotStatus antiBotStatus() {
        RuntimeHandle runtime = runtime();
        return runtime == null ? AntiBotStatus.inactive() : runtime.antiBotStatus();
    }

    @Override
    public BuilderStatus builderStatus() {
        RuntimeHandle runtime = runtime();
        return runtime == null ? BuilderStatus.inactive() : runtime.builderStatus();
    }

    @Override
    public BedrockStatus bedrockStatus() {
        RuntimeHandle runtime = runtime();
        return runtime == null ? BedrockStatus.inactive() : runtime.bedrockStatus();
    }

    @Override
    public List<StrikeInfo> strikes(int limit) {
        RuntimeHandle runtime = runtime();
        if (runtime == null || limit <= 0) {
            return List.of();
        }
        List<EscalatingBlockPolicy.StrikeEntry> entries = runtime.strikeEntries();
        int count = Math.min(limit, entries.size());
        List<StrikeInfo> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            EscalatingBlockPolicy.StrikeEntry entry = entries.get(i);
            result.add(new StrikeInfo(
                    entry.ipKey(),
                    entry.strikes(),
                    Instant.ofEpochMilli(entry.lastOffenseMillis())
            ));
        }
        return List.copyOf(result);
    }

    @Override
    public StrikeStatus strikeStatus() {
        RuntimeHandle runtime = runtime();
        if (runtime == null) {
            return StrikeStatus.inactive();
        }
        return new StrikeStatus(
                runtime.trackedStrikeEntries(),
                runtime.maxStrikeEntries(),
                runtime.strikeEvictions());
    }

    @Override
    public int clearStrikeHistory() {
        RuntimeHandle runtime = runtime();
        if (runtime == null || !runtime.isActive()) {
            return 0;
        }
        int removed = runtime.clearStrikeHistory();
        if (removed > 0) {
            runtime.flushState();
        }
        return removed;
    }

    @Override
    public boolean clearStrikeHistory(String ipOrGuardKey) {
        RuntimeHandle runtime = runtime();
        if (runtime == null || !runtime.isActive()) {
            return false;
        }
        String key = normalize(runtime, ipOrGuardKey);
        if (key == null) {
            return false;
        }
        boolean removed = runtime.clearStrikeHistory(key);
        if (removed) {
            runtime.flushState();
        }
        return removed;
    }

    @Override
    public ProxyStatus proxyStatus() {
        RuntimeHandle runtime = runtime();
        return runtime == null ? ProxyStatus.inactive() : runtime.proxyStatus();
    }

    @Override
    public void openHistoryGui(Player player) {
        if (player != null) {
            plugin.openHistoryGui(player);
        }
    }

    private static String normalize(RuntimeHandle runtime, String input) {
        if (runtime == null || input == null || input.isBlank()) {
            return null;
        }
        return IpUtils.parseLiteralKey(input.trim(), runtime.ipv6PrefixLength());
    }
}
