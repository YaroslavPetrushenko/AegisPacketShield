package dev.aegisps.api;

/**
 * Active IP blocklist composition and automatic-block cap counters.
 * {@code maxAutomaticEntries} is the configured
 * {@code connection-guard.auto-block.max-entries}; {@code automaticEvictions}
 * counts automatic entries removed by the cap since the active runtime loaded
 * the blocklist.
 */
public record BlocklistStatus(
        int activeEntries,
        int automaticEntries,
        int manualEntries,
        int maxAutomaticEntries,
        long automaticEvictions
) {
    public BlocklistStatus {
        if (activeEntries < 0 || automaticEntries < 0 || manualEntries < 0
                || maxAutomaticEntries < 0 || automaticEvictions < 0L) {
            throw new IllegalArgumentException("blocklist counters must not be negative");
        }
        if ((long) automaticEntries + manualEntries != activeEntries) {
            throw new IllegalArgumentException("activeEntries must equal automaticEntries + manualEntries");
        }
    }

    public static BlocklistStatus inactive() {
        return new BlocklistStatus(0, 0, 0, 0, 0L);
    }
}
