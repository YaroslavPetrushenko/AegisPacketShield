package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandRuleMatcherTest {
    private static Settings.CommandRulesConfig rules(
            boolean enabled,
            List<String> commands,
            List<String> tabPrefixes,
            List<String> tabSubstrings
    ) {
        return new Settings.CommandRulesConfig(enabled, commands, tabPrefixes, tabSubstrings);
    }

    @Test
    void blockedCommandsMatchAfterWhitespaceSlashAndCaseNormalization() {
        Settings.CommandRulesConfig rules = rules(
                true,
                List.of("//calc", "/mv help ^", "/$"),
                List.of(),
                List.of()
        );
        CommandRuleMatcher.Match calc = CommandRuleMatcher.matchCommand(
                "  //CALC    1+1  topsecret", rules);
        assertEquals("command-denied", calc.check());
        assertEquals("matched blocked command prefix //calc", calc.detail());
        assertFalse(calc.detail().contains("topsecret"));

        CommandRuleMatcher.Match mv = CommandRuleMatcher.matchCommand("mv   help   ^", rules);
        assertEquals("command-denied", mv.check());
        assertEquals("matched blocked command prefix /mv help ^", mv.detail());

        CommandRuleMatcher.Match dollar = CommandRuleMatcher.matchCommand("$", rules);
        assertEquals("command-denied", dollar.check());
        assertEquals("matched blocked command prefix /$", dollar.detail());

        assertNull(CommandRuleMatcher.matchCommand("execute if entity @s run say hi", rules));
        assertNull(CommandRuleMatcher.matchCommand("calculator", rules));
        assertNull(CommandRuleMatcher.matchCommand("  ", rules));
    }

    @Test
    void tabRulesAreCaseInsensitiveAndSlashTolerant() {
        Settings.CommandRulesConfig rules = rules(
                true,
                List.of(),
                List.of("//to", "/calc "),
                List.of("targetoffset", "for(")
        );
        CommandRuleMatcher.Match prefixed = CommandRuleMatcher.matchTab("  //TO target", rules);
        assertEquals("command-suggestion-denied", prefixed.check());
        assertTrue(prefixed.detail().contains("\"//to\""));

        CommandRuleMatcher.Match slashAdded = CommandRuleMatcher.matchTab("calc 1+1", rules);
        assertEquals("command-suggestion-denied", slashAdded.check());
        assertTrue(slashAdded.detail().contains("\"/calc \""));

        CommandRuleMatcher.Match substring = CommandRuleMatcher.matchTab(
                "teleport TARGETOFFSET 1 2 3", rules);
        assertEquals("command-suggestion-denied", substring.check());
        assertTrue(substring.detail().contains("\"targetoffset\""));

        assertEquals("command-suggestion-denied",
                CommandRuleMatcher.matchTab("/some for( value", rules).check());
        assertNull(CommandRuleMatcher.matchTab("town", rules));
        assertNull(CommandRuleMatcher.matchTab("", rules));
    }

    @Test
    void disabledOrEmptyRulesNeverMatch() {
        Settings.CommandRulesConfig disabled = rules(false, List.of("//calc"), List.of("//to"),
                List.of("targetoffset"));
        assertNull(CommandRuleMatcher.matchCommand("//calc 1+1", disabled));
        assertNull(CommandRuleMatcher.matchTab("//to 1", disabled));

        Settings.CommandRulesConfig empty = rules(true, List.of(), List.of(), List.of());
        assertNull(CommandRuleMatcher.matchCommand("//calc 1+1", empty));
        assertNull(CommandRuleMatcher.matchTab("//to 1", empty));
        assertNull(CommandRuleMatcher.matchCommand(null, empty));
        assertNull(CommandRuleMatcher.matchTab(null, empty));
    }
}
