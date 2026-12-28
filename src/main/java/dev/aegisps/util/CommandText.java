package dev.aegisps.util;

import java.util.Locale;

/** Normalization shared by validated command/tab-completion rules and packet matching. */
public final class CommandText {
    private CommandText() {
    }

    /**
     * Produces the canonical slash-command form used by configured prefixes:
     * trimmed, internal whitespace collapsed to one space, one leading slash
     * added when absent, and lower-cased.
     */
    public static String normalizeCommand(String raw) {
        if (raw == null) {
            return "";
        }
        String normalized = raw.strip().replaceAll("\\s+", " ");
        if (normalized.isEmpty()) {
            return "";
        }
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        return normalized.toLowerCase(Locale.ROOT);
    }

    /** Tab patterns are literal and case-insensitive; trailing spaces are significant. */
    public static String normalizeTabPattern(String raw) {
        return raw == null ? "" : raw.toLowerCase(Locale.ROOT);
    }
}
