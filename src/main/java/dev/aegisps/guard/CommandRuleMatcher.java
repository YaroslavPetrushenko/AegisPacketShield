package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import dev.aegisps.util.CommandText;

import java.util.Locale;

/**
 * Matches player commands and tab-completion text against configured deny
 * rules. Returned details contain only the matched rule, never the player's
 * full command text, so alerts and violation history stay content-free.
 */
public final class CommandRuleMatcher {
    private CommandRuleMatcher() {
    }

    public record Match(String check, String detail) {
    }

    public static Match matchCommand(String command, Settings.CommandRulesConfig rules) {
        if (rules == null || !rules.enabled()) {
            return null;
        }
        String normalized = CommandText.normalizeCommand(command);
        if (normalized.isEmpty()) {
            return null;
        }
        for (String configured : rules.blockedCommandPrefixes()) {
            String rule = CommandText.normalizeCommand(configured);
            if (!rule.isEmpty() && normalized.startsWith(rule)) {
                return new Match("command-denied", "matched blocked command prefix " + rule);
            }
        }
        return null;
    }

    public static Match matchTab(String text, Settings.CommandRulesConfig rules) {
        if (rules == null || !rules.enabled() || text == null) {
            return null;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        String stripped = text.stripLeading().toLowerCase(Locale.ROOT);
        String slashlessVariant = stripped.startsWith("/") ? stripped : "/" + stripped;

        for (String configured : rules.blockedTabPrefixes()) {
            String rule = CommandText.normalizeTabPattern(configured);
            if (rule.isEmpty()) {
                continue;
            }
            if (lower.startsWith(rule) || stripped.startsWith(rule)
                    || slashlessVariant.startsWith(rule)) {
                return new Match("command-suggestion-denied",
                        "matched blocked tab prefix \"" + rule + "\"");
            }
        }
        for (String configured : rules.blockedTabSubstrings()) {
            String rule = CommandText.normalizeTabPattern(configured);
            if (rule.isEmpty()) {
                continue;
            }
            if (lower.contains(rule) || slashlessVariant.contains(rule)) {
                return new Match("command-suggestion-denied",
                        "matched blocked tab substring \"" + rule + "\"");
            }
        }
        return null;
    }
}
