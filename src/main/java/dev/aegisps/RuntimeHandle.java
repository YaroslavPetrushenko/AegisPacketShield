package dev.aegisps;

import dev.aegisps.api.ViolationRecord;
import dev.aegisps.api.AntiBotStatus;
import dev.aegisps.api.BlocklistStatus;
import dev.aegisps.api.BedrockStatus;
import dev.aegisps.api.BuilderStatus;
import dev.aegisps.api.ProxyStatus;
import dev.aegisps.antibot.EscalatingBlockPolicy;
import dev.aegisps.guard.GuardMetrics;
import dev.aegisps.guard.IpBlockStore;

import java.util.List;

/** Lifecycle abstraction for the native Paper runtime and the PacketEvents compatibility runtime. */
public interface RuntimeHandle {
    String modeName();

    boolean isActive();

    GuardMetrics metrics();

    int sessionCount();

    int ipv6PrefixLength();

    List<ViolationRecord> recentViolations(int limit);

    List<IpBlockStore.BlockEntry> blockedIps();

    BlocklistStatus blocklistStatus();

    boolean isBlocked(String ipKey);

    boolean blockIp(String ipKey, long expiresAtMillis, String reason);

    boolean unblockIp(String ipKey);

    AntiBotStatus antiBotStatus();

    BuilderStatus builderStatus();

    BedrockStatus bedrockStatus();

    List<EscalatingBlockPolicy.StrikeEntry> strikeEntries();

    int trackedStrikeEntries();

    long strikeEvictions();

    int clearStrikeHistory();

    boolean clearStrikeHistory(String ipKey);

    int maxStrikeEntries();

    ProxyStatus proxyStatus();

    /** Persists dirty blocklist and strike-history state immediately. */
    void flushState();

    /** Stops accepting work and detaches hooks/listeners. Must be safe to call more than once. */
    void deactivate();

    /** Persists state and releases resources. Called after {@link #deactivate()}. */
    void shutdown();
}
