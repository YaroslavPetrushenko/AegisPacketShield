package dev.aegisps.api;

import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.List;

/**
 * Public service API for AegisPacketShield. Obtain it from Bukkit's
 * {@code ServicesManager} as {@code AegisPacketShieldApi.class}, or from
 * {@code AegisPacketShieldPlugin#api()}.
 *
 * <p>All methods are safe to call from async and Folia threads. Mutating
 * operations are applied immediately; blocking methods do not kick players
 * that are already online (use the normal /aps banip command for that).</p>
 */
public interface AegisPacketShieldApi {
    /** Currently active runtime mode, or {@code inactive} while disabled. */
    String runtimeMode();

    boolean isActive();

    /** Current counter snapshot. Never null. */
    AegisMetrics metrics();

    /**
     * Most recent violations, newest first.
     *
     * @param limit maximum records to return; non-positive returns an empty list
     */
    List<ViolationRecord> recentViolations(int limit);

    /** Active IP blocks, oldest first. Expired entries are excluded. */
    List<BlockedIp> blockedIps();

    /**
     * Active blocklist composition and automatic-block cap counters. Both
     * trackers count only active, unexpired entries; evictions count automatic
     * entries removed by the cap since the runtime loaded the blocklist.
     * Added in 2.17.0.
     */
    default BlocklistStatus blocklistStatus() {
        return BlocklistStatus.inactive();
    }

    /**
     * Checks whether an IP literal or IPv6 guard key is blocked.
     */
    boolean isBlocked(String ipOrGuardKey);

    /**
     * Adds or replaces a block. A null or zero duration creates a permanent block.
     *
     * @return true when the input was valid and the active runtime accepted the block
     */
    boolean blockIp(String ipOrGuardKey, Duration duration, String reason);

    /** Removes a block. Returns true when an active block existed. */
    boolean unblockIp(String ipOrGuardKey);

    /** Current adaptive anti-bot scale and its lifetime counters. */
    AntiBotStatus antiBotStatus();

    /**
     * Builder/printer mode configuration and currently active session count.
     * Manual permission holders and automatically detected builders are both
     * counted. Added in 2.28.0.
     */
    default BuilderStatus builderStatus() {
        return BuilderStatus.inactive();
    }

    /**
     * Geyser/Floodgate Bedrock profile configuration, Floodgate API availability
     * and currently connected Bedrock-profiled sessions. Added in 2.29.0.
     */
    default BedrockStatus bedrockStatus() {
        return BedrockStatus.inactive();
    }

    /**
     * Active escalating-block strike entries, ordered by strike count (highest
     * first) and then by last-offense recency. Expired entries are excluded.
     * Added in 2.15.0.
     *
     * @param limit maximum entries to return; non-positive returns an empty list
     */
    default List<StrikeInfo> strikes(int limit) {
        return List.of();
    }

    /** Bounded strike-history summary for the active runtime. Added in 2.15.0. */
    default StrikeStatus strikeStatus() {
        return StrikeStatus.inactive();
    }

    /**
     * Clears all active escalating-block strike history without changing any
     * active IP blocks. Returns the number of removed entries. Added in 2.19.0.
     */
    default int clearStrikeHistory() {
        return 0;
    }

    /**
     * Clears strike history for one IPv4/IPv6 address literal (IPv6 is grouped by
     * the configured prefix) without changing its block. Returns true when an
     * entry was removed. Added in 2.19.0.
     */
    default boolean clearStrikeHistory(String ipOrGuardKey) {
        return false;
    }

    /**
     * Proxy forwarding state and counters. When forwarding is active, logged-in
     * players behind the proxy use their server-forwarded client IP for blocklist,
     * per-IP session limits, packet auto-blocks and eviction.
     */
    ProxyStatus proxyStatus();

    /**
     * Opens the read-only recent-violations / blocked-IPs GUI for a player.
     * Safe to call from any thread; scheduling is handled internally.
     */
    void openHistoryGui(Player player);
}
