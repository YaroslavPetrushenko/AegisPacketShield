package dev.aegisps.api;

/**
 * Bounded strike-history summary. {@code maxEntries} is the configured
 * {@code anti-bot.max-strike-entries}; {@code evictions} counts cap evictions
 * since the active runtime was created.
 */
public record StrikeStatus(
        int trackedEntries,
        int maxEntries,
        long evictions
) {
    public StrikeStatus {
        if (trackedEntries < 0 || maxEntries < 0 || evictions < 0L) {
            throw new IllegalArgumentException("strike counters must not be negative");
        }
    }

    public static StrikeStatus inactive() {
        return new StrikeStatus(0, 0, 0L);
    }
}
