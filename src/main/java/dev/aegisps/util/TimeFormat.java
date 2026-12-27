package dev.aegisps.util;

/** Short duration labels for commands, alerts and logs. */
public final class TimeFormat {
    private TimeFormat() {
    }

    public static String humanSeconds(long totalSeconds) {
        if (totalSeconds <= 0) {
            return "0s";
        }
        long days = totalSeconds / 86_400;
        long hours = (totalSeconds % 86_400) / 3_600;
        long minutes = (totalSeconds % 3_600) / 60;
        long seconds = totalSeconds % 60;
        StringBuilder out = new StringBuilder();
        append(out, days, "d");
        append(out, hours, "h");
        append(out, minutes, "m");
        append(out, seconds, "s");
        return out.toString();
    }

    private static void append(StringBuilder out, long value, String suffix) {
        if (value <= 0) {
            return;
        }
        if (!out.isEmpty()) {
            out.append(' ');
        }
        out.append(value).append(suffix);
    }
}
