package dev.aegisps.compat;

import dev.aegisps.config.Settings;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class CompatPacketRulesTest {
    @Test
    void structureAndJigsawPayloadLimitsAreValidated() throws Exception {
        Settings settings = defaultSettings();
        Settings.PayloadLimits limits = settings.packetGuard().payloadLimits();
        String n128 = "n".repeat(128);
        String n129 = "n".repeat(129);
        String m128 = "m".repeat(128);
        String m129 = "m".repeat(129);
        String f2048 = "f".repeat(2048);
        String f2049 = "f".repeat(2049);

        assertNull(CompatPacketRules.validateStructure(n128, m128, limits));
        assertEquals("structure-name-length",
                CompatPacketRules.validateStructure(n129, "ok", limits).check());
        assertEquals("structure-metadata-length",
                CompatPacketRules.validateStructure("ok", m129, limits).check());

        assertNull(CompatPacketRules.validateJigsaw(n128, n128, n128, f2048, limits));
        assertEquals("jigsaw-name-length",
                CompatPacketRules.validateJigsaw(n129, "t", "p", "f", limits).check());
        assertEquals("jigsaw-target-length",
                CompatPacketRules.validateJigsaw("n", n129, "p", "f", limits).check());
        assertEquals("jigsaw-pool-length",
                CompatPacketRules.validateJigsaw("n", "t", n129, "f", limits).check());
        assertEquals("jigsaw-final-state-length",
                CompatPacketRules.validateJigsaw("n", "t", "p", f2049, limits).check());
    }

    @Test
    void recipeAndCookiePayloadLimitsAreValidated() throws Exception {
        Settings settings = defaultSettings();
        Settings.PayloadLimits limits = settings.packetGuard().payloadLimits();
        String r128 = "r".repeat(128);
        String r129 = "r".repeat(129);
        String k128 = "k".repeat(128);
        String k129 = "k".repeat(129);

        assertNull(CompatPacketRules.validateRecipe("place-recipe", r128, limits.recipeIdChars()));
        assertNull(CompatPacketRules.validateRecipe("recipe-book", r128, limits.recipeIdChars()));
        assertEquals("place-recipe-length",
                CompatPacketRules.validateRecipe("place-recipe", r129, limits.recipeIdChars()).check());
        assertEquals("recipe-book-length",
                CompatPacketRules.validateRecipe("recipe-book", r129, limits.recipeIdChars()).check());

        assertNull(CompatPacketRules.validateCookie(k128, new byte[5120], limits));
        assertEquals("cookie-key-length",
                CompatPacketRules.validateCookie(k129, new byte[5120], limits).check());
        assertEquals("cookie-payload-length",
                CompatPacketRules.validateCookie(k128, new byte[5121], limits).check());
    }

    @Test
    void commandAndTabContentRulesRunAfterLengthChecks() throws Exception {
        Settings settings = defaultSettings();
        CompatPacketRules.Violation command = CompatPacketRules.validateCommand(
                "  MV   HELP   ^ topsecret", settings);
        assertEquals("command-denied", command.check());
        assertEquals("matched blocked command prefix /mv help ^", command.detail());
        assertFalse(command.detail().contains("topsecret"));
        assertNull(CompatPacketRules.validateCommand(
                "execute if entity @s run say hi", settings));

        CompatPacketRules.Violation tab = CompatPacketRules.validateTabComplete(
                "//CALC 1+1", settings);
        assertEquals("command-suggestion-denied", tab.check());

        CompatPacketRules.Violation lengthFirst = CompatPacketRules.validateCommand(
                "//calc " + "x".repeat(2000), settings);
        assertEquals("command-length", lengthFirst.check());
    }

    private static Settings defaultSettings() throws Exception {
        try (InputStream stream = CompatPacketRulesTest.class.getResourceAsStream("/config.yml")) {
            String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return Settings.load(YamlConfiguration.loadConfiguration(new StringReader(text)));
        }
    }
}
