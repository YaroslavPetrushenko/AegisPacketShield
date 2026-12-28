package dev.aegisps.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsTest {
    private static String bundledConfig() throws Exception {
        try (InputStream stream = SettingsTest.class.getResourceAsStream("/config.yml")) {
            assertNotNull(stream, "bundled config.yml must be on the test classpath");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static YamlConfiguration yaml(String text) throws Exception {
        try (Reader reader = new StringReader(text)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }

    @Test
    void bundledConfigLoadsWithExpectedDefaults() throws Exception {
        Settings settings = Settings.load(yaml(bundledConfig()));
        assertTrue(settings.connectionGuard().enabled());
        assertFalse(settings.connectionGuard().behindProxy());
        assertEquals(64, settings.connectionGuard().ipv6PrefixLength());
        assertEquals(6, settings.connectionGuard().maxConnectionsPerIp());
        assertEquals(8, settings.connectionGuard().autoBlock().violations());
        assertEquals(0, settings.connectionGuard().whitelist().size());
        assertEquals(524288, settings.frameGuard().maxFrameBytes());
        assertEquals(524288, settings.frameGuard().maxCompressedFrameBytes());
        assertEquals(200, (int) settings.frameGuard().frameBurst());
        assertTrue(settings.packetGuard().enabled());
        assertEquals(Settings.RATE_LIMIT_KEYS.size(), settings.packetGuard().rateLimits().size());
        for (String key : Settings.RATE_LIMIT_KEYS) {
            assertTrue(settings.packetGuard().rateLimits().containsKey(key), "missing rate limit " + key);
        }
        assertEquals(256, settings.packetGuard().payloadLimits().chatChars());
        assertEquals(5.0, settings.alertCooldownSeconds());
    }

    @Test
    void rejectsOutOfRangeSizeAndRate() throws Exception {
        String config = bundledConfig();
        Settings.SettingsException frame = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("max-frame-bytes: 524288", "max-frame-bytes: 99999999"))));
        assertTrue(frame.getMessage().contains("frame-guard.max-frame-bytes"));

        Settings.SettingsException compressed = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "max-compressed-frame-bytes: 524288", "max-compressed-frame-bytes: 99999999"))));
        assertTrue(compressed.getMessage().contains("frame-guard.max-compressed-frame-bytes"));

        Settings.SettingsException rate = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("frames-per-second: 100.0", "frames-per-second: 0.0"))));
        assertTrue(rate.getMessage().contains("frame-guard.frames-per-second"));
    }

    @Test
    void rejectsMissingRequiredKeyAndMalformedTypes() throws Exception {
        String config = bundledConfig();
        Settings.SettingsException missing = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("    chat: { rate: 3.0, burst: 5 }\n", ""))));
        assertTrue(missing.getMessage().contains("packet-guard.rate-limits.chat"));

        Settings.SettingsException type = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("max-connections-per-ip: 6", "max-connections-per-ip: many"))));
        assertTrue(type.getMessage().contains("connection-guard.max-connections-per-ip"));
    }

    @Test
    void missingCompressedFrameLimitFallsBackToMaxFrameLimit() throws Exception {
        String oldConfig = bundledConfig().replace("  max-compressed-frame-bytes: 524288\n", "");
        Settings settings = Settings.load(yaml(oldConfig));
        assertEquals(settings.frameGuard().maxFrameBytes(), settings.frameGuard().maxCompressedFrameBytes());
    }

    @Test
    void normalizesWhitelistAndBypassNames() throws Exception {
        String config = bundledConfig()
                .replace("  whitelist: []", "  whitelist:\n    - 203.0.113.7\n    - 2001:db8:1:2::10\n    - \"*\"")
                .replace("  bypass-players: []", "  bypass-players:\n    - Steve\n    - \"  Alex \"");
        Settings settings = Settings.load(yaml(config));
        assertTrue(settings.connectionGuard().whitelist().contains("203.0.113.7"));
        assertTrue(settings.connectionGuard().whitelist().contains("2001:db8:1:2:0:0:0:0/64"));
        assertTrue(settings.connectionGuard().whitelist().contains("*"));
        assertTrue(settings.packetGuard().bypassPlayers().contains("steve"));
        assertTrue(settings.packetGuard().bypassPlayers().contains("alex"));
    }

    @Test
    void invalidWhitelistEntryIsRejectedWithPath() throws Exception {
        String config = bundledConfig().replace("  whitelist: []", "  whitelist:\n    - not-an-ip");
        Settings.SettingsException error = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config)));
        assertTrue(error.getMessage().contains("connection-guard.whitelist"));
    }
}
