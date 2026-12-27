package dev.aegisps.util;

import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses compact ban durations such as {@code 30s}, {@code 10m}, {@code 1h30m},
 * {@code 7d}, {@code 2w} and the permanent keywords {@code perm}/{@code permanent}.
 */
public final class DurationParser {
    private static final Set<String> PERMANENT = Set.of("perm", "permanent", "forever");
    private static final Pattern PART = Pattern.compile("(\\d+)([smhdw])");
    private static final long MAX_SECONDS = 3_650L * 86_400L;

    private DurationParser() {
    }

    /**
     * @return {@link Duration#ZERO} for a permanent block, another duration for a
     *         timed block, or {@code null} when the input is invalid
     */
    public static Duration parse(String input) {
        if (input == null) {
            return null;
        }
        String value = input.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            return null;
        }
        if (PERMANENT.contains(value)) {
            return Duration.ZERO;
        }
        Matcher matcher = PART.matcher(value);
        int position = 0;
        long total = 0;
        boolean found = false;
        while (matcher.find()) {
            if (matcher.start() != position) {
                return null;
            }
            position = matcher.end();
            found = true;
            long amount;
            try {
                amount = Long.parseLong(matcher.group(1));
            } catch (NumberFormatException overflow) {
                return null;
            }
            long multiplier = switch (matcher.group(2)) {
                case "s" -> 1L;
                case "m" -> 60L;
                case "h" -> 3_600L;
                case "d" -> 86_400L;
                case "w" -> 604_800L;
                default -> -1L;
            };
            try {
                total = Math.addExact(total, Math.multiplyExact(amount, multiplier));
            } catch (ArithmeticException overflow) {
                return null;
            }
            if (total > MAX_SECONDS) {
                return null;
            }
        }
        if (!found || position != value.length() || total <= 0) {
            return null;
        }
        return Duration.ofSeconds(total);
    }

    /** Heuristic used by /aps banip to decide whether the second token is a duration. */
    public static boolean looksLikeDuration(String token) {
        if (token == null) {
            return false;
        }
        String value = token.trim().toLowerCase(Locale.ROOT);
        return PERMANENT.contains(value) || (!value.isEmpty() && Character.isDigit(value.charAt(0)));
    }
}
