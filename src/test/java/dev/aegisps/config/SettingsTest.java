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
        assertEquals(50_000, settings.connectionGuard().autoBlock().maxEntries());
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
        assertEquals(128, settings.packetGuard().payloadLimits().structureNameChars());
        assertEquals(128, settings.packetGuard().payloadLimits().structureMetadataChars());
        assertEquals(128, settings.packetGuard().payloadLimits().jigsawNameChars());
        assertEquals(128, settings.packetGuard().payloadLimits().jigsawTargetChars());
        assertEquals(128, settings.packetGuard().payloadLimits().jigsawPoolChars());
        assertEquals(2048, settings.packetGuard().payloadLimits().jigsawFinalStateChars());
        assertEquals(128, settings.packetGuard().payloadLimits().recipeIdChars());
        assertEquals(128, settings.packetGuard().payloadLimits().cookieKeyChars());
        assertEquals(5120, settings.packetGuard().payloadLimits().cookiePayloadBytes());
        assertTrue(settings.packetGuard().rateViolation().enabled());
        assertEquals(5, settings.packetGuard().rateViolation().kickAt());
        assertEquals(1, settings.packetGuard().rateViolation().episodeSeconds());
        assertEquals(30, settings.packetGuard().rateViolation().decaySeconds());
        assertTrue(settings.packetGuard().commandRules().enabled());
        assertTrue(settings.packetGuard().commandRules().blockedCommandPrefixes().contains("//calc"));
        assertFalse(settings.packetGuard().commandRules().blockedCommandPrefixes().contains("/execute"));
        assertTrue(settings.packetGuard().commandRules().blockedTabPrefixes().contains("//to"));
        assertTrue(settings.packetGuard().commandRules().blockedTabSubstrings().contains("targetoffset"));
        assertTrue(settings.packetGuard().builderMode().enabled());
        assertEquals("aegisps.builder", settings.packetGuard().builderMode().permission());
        assertTrue(settings.packetGuard().builderMode().autoDetect());
        assertEquals(10, settings.packetGuard().builderMode().placeThreshold());
        assertEquals(2, settings.packetGuard().builderMode().windowSeconds());
        assertEquals(30, settings.packetGuard().builderMode().idleSeconds());
        assertEquals(4.0, settings.packetGuard().builderMode().rateMultiplier());
        assertTrue(settings.packetGuard().bedrockProfile().enabled());
        assertTrue(settings.packetGuard().bedrockProfile().detectFloodgate());
        assertTrue(settings.packetGuard().bedrockProfile().players().isEmpty());
        assertEquals(2.0, settings.packetGuard().bedrockProfile().rateMultiplier());
        assertEquals(5.0, settings.alerts().cooldownSeconds());
        assertEquals("", settings.alerts().webhookUrl());
        assertTrue(settings.alerts().historyEnabled());
        assertEquals(14, settings.alerts().historyRetentionDays());
        assertEquals(5000, settings.alerts().historyMaxEntries());
        assertTrue(settings.antiBot().enabled());
        assertTrue(settings.antiBot().adaptiveRateLimit());
        assertEquals(0.25, settings.antiBot().minRateScale());
        assertEquals(4.0, settings.antiBot().saturationPoints());
        assertEquals(30, settings.antiBot().recoverySeconds());
        assertTrue(settings.antiBot().escalatingBlocks());
        assertEquals(2.0, settings.antiBot().escalationMultiplier());
        assertEquals(86400, settings.antiBot().maxBlockSeconds());
        assertEquals(86400, settings.antiBot().blockMemorySeconds());
        assertEquals(50_000, settings.antiBot().maxStrikeEntries());
        assertTrue(settings.proxy().useForwardedAddress());
        assertTrue(settings.proxy().trustedProxies().isEmpty());
    }

    @Test
    void legacyAntiBotSectionWithoutStrikeCapUsesDefault() throws Exception {
        String legacy = bundledConfig().replaceAll("(?m)^  max-strike-entries: 50000\\r?\\n", "");
        assertFalse(legacy.contains("max-strike-entries"), "fixture must omit the new key");
        Settings settings = Settings.load(yaml(legacy));
        assertEquals(50_000, settings.antiBot().maxStrikeEntries());
    }

    @Test
    void legacyAutoBlockSectionWithoutEntryCapUsesDefault() throws Exception {
        String legacy = bundledConfig().replaceAll("(?m)^    max-entries: 50000\\r?\\n", "");
        assertFalse(legacy.contains("    max-entries: 50000"), "fixture must omit the auto-block key");
        Settings settings = Settings.load(yaml(legacy));
        assertEquals(50_000, settings.connectionGuard().autoBlock().maxEntries());
    }

    @Test
    void legacyPayloadLimitsWithoutStructureAndJigsawKeysUseDefaults() throws Exception {
        String legacy = bundledConfig()
                .replaceAll("(?m)^    structure-name-chars: 128\\r?\\n", "")
                .replaceAll("(?m)^    structure-metadata-chars: 128\\r?\\n", "")
                .replaceAll("(?m)^    jigsaw-name-chars: 128\\r?\\n", "")
                .replaceAll("(?m)^    jigsaw-target-chars: 128\\r?\\n", "")
                .replaceAll("(?m)^    jigsaw-pool-chars: 128\\r?\\n", "")
                .replaceAll("(?m)^    jigsaw-final-state-chars: 2048\\r?\\n", "")
                .replaceAll("(?m)^    recipe-id-chars: 128\\r?\\n", "")
                .replaceAll("(?m)^    cookie-key-chars: 128\\r?\\n", "")
                .replaceAll("(?m)^    cookie-payload-bytes: 5120\\r?\\n", "");
        assertFalse(legacy.contains("structure-name-chars"), "fixture must omit the new key");
        Settings settings = Settings.load(yaml(legacy));
        Settings.PayloadLimits limits = settings.packetGuard().payloadLimits();
        assertEquals(128, limits.structureNameChars());
        assertEquals(128, limits.structureMetadataChars());
        assertEquals(128, limits.jigsawNameChars());
        assertEquals(128, limits.jigsawTargetChars());
        assertEquals(128, limits.jigsawPoolChars());
        assertEquals(2048, limits.jigsawFinalStateChars());
        assertEquals(128, limits.recipeIdChars());
        assertEquals(128, limits.cookieKeyChars());
        assertEquals(5120, limits.cookiePayloadBytes());
    }

    @Test
    void legacyPacketGuardWithoutViolationLevelUsesDefaults() throws Exception {
        String legacy = bundledConfig()
                .replaceAll("(?ms)^  violation-level:\\s*\\n.*?(?=^  # Format:)", "");
        assertFalse(legacy.contains("violation-level"), "fixture must omit the new section");
        Settings settings = Settings.load(yaml(legacy));
        assertTrue(settings.packetGuard().rateViolation().enabled());
        assertEquals(5, settings.packetGuard().rateViolation().kickAt());
        assertEquals(1, settings.packetGuard().rateViolation().episodeSeconds());
        assertEquals(30, settings.packetGuard().rateViolation().decaySeconds());
    }

    @Test
    void legacyViolationLevelWithoutEpisodeIntervalUsesOneSecond() throws Exception {
        String legacy = bundledConfig().replaceAll("(?m)^    episode-seconds: 1\\r?\\n", "");
        assertFalse(legacy.lines().anyMatch(line -> line.equals("    episode-seconds: 1")),
                "fixture must omit the new key");
        Settings settings = Settings.load(yaml(legacy));
        assertEquals(1, settings.packetGuard().rateViolation().episodeSeconds());
        assertEquals(5, settings.packetGuard().rateViolation().kickAt());
    }

    @Test
    void legacyCommandRulesSectionUsesConservativeDefaults() throws Exception {
        String legacy = bundledConfig()
                .replaceAll("(?ms)^  command-rules:\\s*\\n.*?(?=^  # Format: check_name)", "");
        assertFalse(legacy.contains("command-rules:"), "fixture must omit the new section");
        Settings settings = Settings.load(yaml(legacy));
        assertTrue(settings.packetGuard().commandRules().enabled());
        assertTrue(settings.packetGuard().commandRules().blockedCommandPrefixes().contains("/mv ^"));
        assertFalse(settings.packetGuard().commandRules().blockedCommandPrefixes().contains("/execute"));
        assertTrue(settings.packetGuard().commandRules().blockedTabPrefixes().contains("//calc "));
    }

    @Test
    void parsesAndNormalizesCommandRules() throws Exception {
        String config = bundledConfig().replaceAll(
                "(?ms)^  command-rules:\\s*\\n.*?(?=^  # Format: check_name)",
                "  command-rules:\n"
                        + "    enabled: false\n"
                        + "    blocked-command-prefixes:\n"
                        + "      - \"MV   HELP   ^\"\n"
                        + "      - \"//Eval\"\n"
                        + "    blocked-tab-prefixes:\n"
                        + "      - \"//To\"\n"
                        + "    blocked-tab-substrings:\n"
                        + "      - \"For(\"\n");
        Settings settings = Settings.load(yaml(config));
        Settings.CommandRulesConfig rules = settings.packetGuard().commandRules();
        assertFalse(rules.enabled());
        assertEquals(java.util.List.of("/mv help ^", "//eval"), rules.blockedCommandPrefixes());
        assertEquals(java.util.List.of("//to"), rules.blockedTabPrefixes());
        assertEquals(java.util.List.of("for("), rules.blockedTabSubstrings());
    }

    @Test
    void rejectsBlankCommandAndTabRules() throws Exception {
        String config = bundledConfig();
        Settings.SettingsException command = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "      - \"//calc\"\n", "      - \"\"\n"))));
        assertTrue(command.getMessage().contains(
                "packet-guard.command-rules.blocked-command-prefixes"));

        Settings.SettingsException tab = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "      - \"//to\"\n", "      - \"   \"\n"))));
        assertTrue(tab.getMessage().contains(
                "packet-guard.command-rules.blocked-tab-prefixes"));
    }

    @Test
    void legacyBuilderModeUsesDefaults() throws Exception {
        String legacy = bundledConfig()
                .replaceAll("(?ms)^  builder-mode:\\s*\\n.*?(?=^  # Format: check_name)", "");
        assertFalse(legacy.contains("builder-mode:"));
        Settings settings = Settings.load(yaml(legacy));
        Settings.BuilderModeConfig builder = settings.packetGuard().builderMode();
        assertTrue(builder.enabled());
        assertEquals("aegisps.builder", builder.permission());
        assertTrue(builder.autoDetect());
        assertEquals(10, builder.placeThreshold());
        assertEquals(2, builder.windowSeconds());
        assertEquals(30, builder.idleSeconds());
        assertEquals(4.0, builder.rateMultiplier());
    }

    @Test
    void parsesBuilderModeValues() throws Exception {
        String config = bundledConfig().replaceAll(
                "(?ms)^  builder-mode:\\s*\\n.*?(?=^  # Format: check_name)",
                "  builder-mode:\n"
                        + "    enabled: false\n"
                        + "    permission: \"custom.builder\"\n"
                        + "    auto-detect: false\n"
                        + "    place-threshold: 5\n"
                        + "    window-seconds: 4\n"
                        + "    idle-seconds: 12\n"
                        + "    rate-multiplier: 2.5\n");
        Settings settings = Settings.load(yaml(config));
        Settings.BuilderModeConfig builder = settings.packetGuard().builderMode();
        assertFalse(builder.enabled());
        assertEquals("custom.builder", builder.permission());
        assertFalse(builder.autoDetect());
        assertEquals(5, builder.placeThreshold());
        assertEquals(4, builder.windowSeconds());
        assertEquals(12, builder.idleSeconds());
        assertEquals(2.5, builder.rateMultiplier());
    }

    @Test
    void rejectsInvalidBuilderModeValues() throws Exception {
        String config = bundledConfig();
        Settings.SettingsException threshold = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "    place-threshold: 10", "    place-threshold: 0"))));
        assertTrue(threshold.getMessage().contains("packet-guard.builder-mode.place-threshold"));

        Settings.SettingsException multiplier = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "    rate-multiplier: 4.0", "    rate-multiplier: 0.5"))));
        assertTrue(multiplier.getMessage().contains("packet-guard.builder-mode.rate-multiplier"));

        Settings.SettingsException permission = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "    permission: \"aegisps.builder\"", "    permission: \"\""))));
        assertTrue(permission.getMessage().contains("packet-guard.builder-mode.permission"));
    }

    @Test
    void legacyBedrockProfileUsesDefaults() throws Exception {
        String legacy = bundledConfig()
                .replaceAll("(?ms)^  bedrock-profile:\\s*\\n.*?(?=^  # Format: check_name)", "");
        assertFalse(legacy.contains("bedrock-profile:"));
        Settings settings = Settings.load(yaml(legacy));
        Settings.BedrockProfileConfig bedrock = settings.packetGuard().bedrockProfile();
        assertTrue(bedrock.enabled());
        assertTrue(bedrock.detectFloodgate());
        assertTrue(bedrock.players().isEmpty());
        assertEquals(2.0, bedrock.rateMultiplier());
    }

    @Test
    void parsesAndNormalizesBedrockProfile() throws Exception {
        String config = bundledConfig().replaceAll(
                "(?ms)^  bedrock-profile:\\s*\\n.*?(?=^  # Format: check_name)",
                "  bedrock-profile:\n"
                        + "    enabled: false\n"
                        + "    detect-floodgate: false\n"
                        + "    players:\n"
                        + "      - AegisBedrock\n"
                        + "      - \"  AegisJava  \"\n"
                        + "    rate-multiplier: 3.5\n");
        Settings settings = Settings.load(yaml(config));
        Settings.BedrockProfileConfig bedrock = settings.packetGuard().bedrockProfile();
        assertFalse(bedrock.enabled());
        assertFalse(bedrock.detectFloodgate());
        assertEquals(java.util.Set.of("aegisbedrock", "aegisjava"), bedrock.players());
        assertEquals(3.5, bedrock.rateMultiplier());
    }

    @Test
    void rejectsInvalidBedrockProfileValues() throws Exception {
        String config = bundledConfig();
        Settings.SettingsException multiplier = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "    rate-multiplier: 2.0", "    rate-multiplier: 6.0"))));
        assertTrue(multiplier.getMessage().contains("packet-guard.bedrock-profile.rate-multiplier"));

        Settings.SettingsException playerType = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "    players: []", "    players:\n      - 123"))));
        assertTrue(playerType.getMessage().contains("packet-guard.bedrock-profile.players"));
    }

    @Test
    void parsesAlertWebhookAndHistorySettings() throws Exception {
        String config = bundledConfig()
                .replace("  webhook-url: \"\"",
                        "  webhook-url: \"http://127.0.0.1:18080/hook/secret\"")
                .replace("    enabled: true\n    retention-days: 14\n    max-entries: 5000",
                        "    enabled: false\n    retention-days: 30\n    max-entries: 12000");
        Settings settings = Settings.load(yaml(config));
        assertEquals("http://127.0.0.1:18080/hook/secret", settings.alerts().webhookUrl());
        assertFalse(settings.alerts().historyEnabled());
        assertEquals(30, settings.alerts().historyRetentionDays());
        assertEquals(12_000, settings.alerts().historyMaxEntries());
    }

    @Test
    void missingAlertHistoryAndWebhookUseBackwardCompatibleDefaults() throws Exception {
        String legacy = bundledConfig()
                .replace("  webhook-url: \"\"\n", "")
                .replace("  history:\n    enabled: true\n    retention-days: 14\n    max-entries: 5000\n", "");
        assertFalse(legacy.contains("webhook-url"));
        assertFalse(legacy.contains("history:"));
        Settings settings = Settings.load(yaml(legacy));
        assertEquals("", settings.alerts().webhookUrl());
        assertTrue(settings.alerts().historyEnabled());
        assertEquals(14, settings.alerts().historyRetentionDays());
        assertEquals(5000, settings.alerts().historyMaxEntries());
    }

    @Test
    void rejectsInvalidAlertWebhookAndHistoryValues() throws Exception {
        String config = bundledConfig();
        Settings.SettingsException scheme = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "  webhook-url: \"\"", "  webhook-url: \"ftp://example.test/hook\""))));
        assertTrue(scheme.getMessage().contains("alerts.webhook-url"));

        Settings.SettingsException malformed = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "  webhook-url: \"\"", "  webhook-url: \"not a url\""))));
        assertTrue(malformed.getMessage().contains("alerts.webhook-url"));

        Settings.SettingsException retention = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "    retention-days: 14", "    retention-days: 0"))));
        assertTrue(retention.getMessage().contains("alerts.history.retention-days"));

        Settings.SettingsException cap = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "    max-entries: 5000", "    max-entries: 99"))));
        assertTrue(cap.getMessage().contains("alerts.history.max-entries"));

        Settings.SettingsException capHigh = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "    max-entries: 5000", "    max-entries: 100001"))));
        assertTrue(capHigh.getMessage().contains("alerts.history.max-entries"));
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

        Settings.SettingsException structure = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "    structure-name-chars: 128", "    structure-name-chars: 0"))));
        assertTrue(structure.getMessage().contains("packet-guard.payload-limits.structure-name-chars"));

        Settings.SettingsException cookie = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace(
                        "    cookie-payload-bytes: 5120", "    cookie-payload-bytes: -1"))));
        assertTrue(cookie.getMessage().contains("packet-guard.payload-limits.cookie-payload-bytes"));

        Settings.SettingsException violationLevel = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("    kick-at: 5", "    kick-at: 0"))));
        assertTrue(violationLevel.getMessage().contains("packet-guard.violation-level.kick-at"));

        Settings.SettingsException episode = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("    episode-seconds: 1", "    episode-seconds: 0"))));
        assertTrue(episode.getMessage().contains("packet-guard.violation-level.episode-seconds"));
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
    void missingAntiBotSectionUsesDefaultsAndNeverCapsBelowBaseDuration() throws Exception {
        String oldConfig = bundledConfig()
                .replace("  duration-seconds: 300\n    # Also block", "  duration-seconds: 120000\n    # Also block")
                .replaceAll("(?ms)^anti-bot:\\s*\\n.*?(?=^frame-guard:)", "");
        assertFalse(oldConfig.contains("anti-bot:"));
        Settings settings = Settings.load(yaml(oldConfig));
        assertTrue(settings.antiBot().enabled());
        assertTrue(settings.antiBot().adaptiveRateLimit());
        assertEquals(0.25, settings.antiBot().minRateScale());
        assertEquals(120000, settings.antiBot().maxBlockSeconds());
        assertEquals(120000, settings.connectionGuard().autoBlock().durationSeconds());
        assertTrue(settings.antiBot().maxBlockSeconds() >= settings.connectionGuard().autoBlock().durationSeconds());
    }

    @Test
    void missingProxySectionUsesForwardingDefaults() throws Exception {
        String oldConfig = bundledConfig().replaceAll("(?ms)^proxy:\\s*\\n.*?(?=^attack-mode:)", "");
        assertFalse(java.util.regex.Pattern.compile("(?m)^proxy:").matcher(oldConfig).find());
        Settings settings = Settings.load(yaml(oldConfig));
        assertTrue(settings.proxy().useForwardedAddress());
        assertTrue(settings.proxy().trustedProxies().isEmpty());
    }

    @Test
    void parsesProxyTrustedRangesAndBoolean() throws Exception {
        String config = bundledConfig()
                .replace("  use-forwarded-address: true", "  use-forwarded-address: false")
                .replace("  trusted-proxies: []",
                        "  trusted-proxies:\n    - 127.0.0.1\n    - 10.0.0.0/8\n    - 2001:db8::/32");
        Settings settings = Settings.load(yaml(config));
        assertFalse(settings.proxy().useForwardedAddress());
        assertEquals(3, settings.proxy().trustedProxies().size());
    }

    @Test
    void rejectsMalformedTrustedProxyEntryWithPath() throws Exception {
        String config = bundledConfig().replace("  trusted-proxies: []",
                "  trusted-proxies:\n    - proxy.example.com");
        Settings.SettingsException error = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config)));
        assertTrue(error.getMessage().contains("proxy.trusted-proxies"));
        assertTrue(error.getMessage().contains("proxy.example.com"));
    }

    @Test
    void rejectsInvalidAntiBotValuesWithPath() throws Exception {
        String config = bundledConfig();
        Settings.SettingsException floor = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("min-rate-scale: 0.25", "min-rate-scale: 0.01"))));
        assertTrue(floor.getMessage().contains("anti-bot.min-rate-scale"));

        Settings.SettingsException cap = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("max-block-seconds: 86400", "max-block-seconds: 60"))));
        assertTrue(cap.getMessage().contains("anti-bot.max-block-seconds"));

        Settings.SettingsException multiplier = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("escalation-multiplier: 2.0", "escalation-multiplier: 0.5"))));
        assertTrue(multiplier.getMessage().contains("anti-bot.escalation-multiplier"));

        Settings.SettingsException saturation = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("saturation-points: 4.0", "saturation-points: 0.1"))));
        assertTrue(saturation.getMessage().contains("anti-bot.saturation-points"));

        Settings.SettingsException strikeCap = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("max-strike-entries: 50000", "max-strike-entries: 99"))));
        assertTrue(strikeCap.getMessage().contains("anti-bot.max-strike-entries"));

        Settings.SettingsException blockCap = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("    max-entries: 50000", "    max-entries: 99"))));
        assertTrue(blockCap.getMessage().contains("connection-guard.auto-block.max-entries"));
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

    @Test
    void bundedFamilyPoliciesDefaultToGlobalViolationValues() throws Exception {
        Settings settings = Settings.load(yaml(bundledConfig()));
        Settings.RateViolationConfig violation = settings.packetGuard().rateViolation();
        assertEquals(Settings.RATE_POLICY_KEYS.size(), violation.familyPolicies().size());
        Settings.RateFamilyPolicy movement = violation.familyPolicies().get("movement");
        assertEquals(Settings.RateAction.DROP, movement.action());
        assertTrue(movement.enabled());
        assertEquals(1, movement.weight());
        assertEquals(1, movement.minVl());
        assertEquals(5, movement.maxVl());
        assertEquals(1, movement.episodeSeconds());
        assertEquals(30, movement.decaySeconds());
        assertEquals("", movement.punishCommand());
        assertEquals(movement, violation.familyPolicies().get("total"));
        assertEquals(movement, violation.familyPolicies().get("frame-rate"));
        assertEquals(movement, violation.familyPolicies().get("frame-bytes"));
    }

    @Test
    void parsesPerFamilyViolationOverridesAndInheritsOmittedFields() throws Exception {
        String config = bundledConfig().replace("    family-policies: {}",
                "    family-policies:\n"
                        + "      movement:\n"
                        + "        action: kick\n"
                        + "        weight: 2\n"
                        + "        min-vl: 2\n"
                        + "        max-vl: 4\n"
                        + "        episode-seconds: 3\n"
                        + "        decay-seconds: 12\n"
                        + "        punish-command: \"/say %player% %check%\"\n"
                        + "      use-item:\n"
                        + "        enabled: false\n"
                        + "        max-vl: 3\n");
        Settings settings = Settings.load(yaml(config));
        Settings.RateFamilyPolicy movement = settings.packetGuard().rateViolation()
                .familyPolicies().get("movement");
        assertEquals(Settings.RateAction.KICK, movement.action());
        assertTrue(movement.enabled());
        assertEquals(2, movement.weight());
        assertEquals(2, movement.minVl());
        assertEquals(4, movement.maxVl());
        assertEquals(3, movement.episodeSeconds());
        assertEquals(12, movement.decaySeconds());
        assertEquals("/say %player% %check%", movement.punishCommand());

        Settings.RateFamilyPolicy useItem = settings.packetGuard().rateViolation()
                .familyPolicies().get("use-item");
        assertFalse(useItem.enabled());
        assertEquals(Settings.RateAction.DROP, useItem.action());
        assertEquals(1, useItem.weight());
        assertEquals(3, useItem.maxVl());
        assertEquals(1, useItem.episodeSeconds());
        assertEquals(30, useItem.decaySeconds());
        assertEquals("", useItem.punishCommand());
    }

    @Test
    void rejectsInvalidFamilyViolationPolicies() throws Exception {
        String config = bundledConfig();
        Settings.SettingsException unknownFamily = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("    family-policies: {}",
                        "    family-policies:\n      mystery:\n        weight: 2\n"))));
        assertTrue(unknownFamily.getMessage().contains(
                "packet-guard.violation-level.family-policies.mystery"));

        Settings.SettingsException unknownField = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("    family-policies: {}",
                        "    family-policies:\n      movement:\n        typo: 2\n"))));
        assertTrue(unknownField.getMessage().contains(
                "packet-guard.violation-level.family-policies.movement.typo"));

        Settings.SettingsException badAction = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("    family-policies: {}",
                        "    family-policies:\n      movement:\n        action: ban\n"))));
        assertTrue(badAction.getMessage().contains(
                "packet-guard.violation-level.family-policies.movement.action"));

        Settings.SettingsException floorAboveCeiling = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("    family-policies: {}",
                        "    family-policies:\n      movement:\n        min-vl: 6\n        max-vl: 4\n"))));
        assertTrue(floorAboveCeiling.getMessage().contains(
                "packet-guard.violation-level.family-policies.movement"));

        Settings.SettingsException zeroWeight = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("    family-policies: {}",
                        "    family-policies:\n      movement:\n        weight: 0\n"))));
        assertTrue(zeroWeight.getMessage().contains(
                "packet-guard.violation-level.family-policies.movement.weight"));

        Settings.SettingsException multilinePunish = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(config.replace("    family-policies: {}",
                        "    family-policies:\n      movement:\n        punish-command: \"say one\\nsay two\"\n"))));
        assertTrue(multilinePunish.getMessage().contains(
                "packet-guard.violation-level.family-policies.movement.punish-command"));
    }

    @Test
    void legacyViolationLevelWithoutFamilyPoliciesUsesDefaults() throws Exception {
        String legacy = bundledConfig().replace("    family-policies: {}\n", "");
        assertFalse(legacy.contains("family-policies:"));
        Settings settings = Settings.load(yaml(legacy));
        Settings.RateViolationConfig violation = settings.packetGuard().rateViolation();
        assertEquals(5, violation.kickAt());
        assertEquals(Settings.RATE_POLICY_KEYS.size(), violation.familyPolicies().size());
        assertTrue(violation.familyPolicies().get("movement").enabled());
        assertEquals(Settings.RateAction.DROP, violation.familyPolicies().get("movement").action());
    }

    @Test
    void bundledItemGuardDefaultsToSafeStructuralPolicy() throws Exception {
        Settings settings = Settings.load(yaml(bundledConfig()));
        Settings.ItemGuardConfig itemGuard = settings.packetGuard().itemGuard();
        assertTrue(itemGuard.enabled());
        assertEquals(Settings.ItemDecodePolicy.STRUCTURAL, itemGuard.decodingPolicy());
        assertEquals(4, itemGuard.maxItemDepth());
        assertEquals(1458, itemGuard.maxItemsPerPacket());
        assertEquals(64, itemGuard.maxNbtDepth());
        assertEquals(1800, itemGuard.maxNbtElementsPerPacket());
        assertEquals(256, itemGuard.maxListArrayElements());
        assertEquals(16, itemGuard.maxProfileProperties());
        assertEquals(8192, itemGuard.maxProfileBytes());
        assertEquals(128, itemGuard.maxComponentsPerItem());
        assertEquals(65536, itemGuard.maxItemPacketBytes());
    }

    @Test
    void itemGuardPolicyAndLimitsCanBeOverridden() throws Exception {
        String config = bundledConfig()
                .replace("    item-decoding-policy: structural", "    item-decoding-policy: CREATIVE")
                .replace("    max-item-depth: 4", "    max-item-depth: 2")
                .replace("    max-components-per-item: 128", "    max-components-per-item: 8");
        Settings.ItemGuardConfig itemGuard = Settings.load(yaml(config))
                .packetGuard().itemGuard();
        assertEquals(Settings.ItemDecodePolicy.CREATIVE, itemGuard.decodingPolicy());
        assertEquals(2, itemGuard.maxItemDepth());
        assertEquals(8, itemGuard.maxComponentsPerItem());
        assertEquals(Settings.ItemDecodePolicy.ALL, Settings.load(yaml(bundledConfig()
                .replace("    item-decoding-policy: structural", "    item-decoding-policy: all")))
                .packetGuard().itemGuard().decodingPolicy());
    }

    @Test
    void legacyConfigWithoutItemGuardUsesSafeDefaults() throws Exception {
        String legacy = bundledConfig().replaceAll(
                "(?ms)^  item-guard:\\R.*?(?=^alerts:)", "");
        assertFalse(legacy.contains("item-guard:"));
        Settings.ItemGuardConfig itemGuard = Settings.load(yaml(legacy))
                .packetGuard().itemGuard();
        assertTrue(itemGuard.enabled());
        assertEquals(Settings.ItemDecodePolicy.STRUCTURAL, itemGuard.decodingPolicy());
        assertEquals(4, itemGuard.maxItemDepth());
        assertEquals(64, itemGuard.maxNbtDepth());
        assertEquals(65536, itemGuard.maxItemPacketBytes());
    }

    @Test
    void invalidItemGuardConfigFailsClosedWithPath() throws Exception {
        Settings.SettingsException policy = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(bundledConfig().replace(
                        "    item-decoding-policy: structural",
                        "    item-decoding-policy: disable-everything"))));
        assertTrue(policy.getMessage().contains(
                "packet-guard.item-guard.item-decoding-policy"));

        Settings.SettingsException depth = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(bundledConfig().replace(
                        "    max-item-depth: 4", "    max-item-depth: 0"))));
        assertTrue(depth.getMessage().contains("packet-guard.item-guard.max-item-depth"));

        Settings.SettingsException nbtDepth = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(bundledConfig().replace(
                        "    max-nbt-depth: 64", "    max-nbt-depth: 513"))));
        assertTrue(nbtDepth.getMessage().contains("packet-guard.item-guard.max-nbt-depth"));

        Settings.SettingsException packetBytes = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(bundledConfig().replace(
                        "    max-item-packet-bytes: 65536",
                        "    max-item-packet-bytes: 32"))));
        assertTrue(packetBytes.getMessage().contains(
                "packet-guard.item-guard.max-item-packet-bytes"));

        Settings.SettingsException missing = assertThrows(Settings.SettingsException.class,
                () -> Settings.load(yaml(bundledConfig().replace(
                        "    max-list-array-elements: 256\n", ""))));
        assertTrue(missing.getMessage().contains(
                "packet-guard.item-guard.max-list-array-elements"));
    }
}
