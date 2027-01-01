package dev.aegisps.config;

import dev.aegisps.util.IpUtils;
import dev.aegisps.util.IpRange;
import dev.aegisps.util.CommandText;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Immutable, validated view of config.yml. Loading is deliberately strict: a
 * typo or an out-of-range value rejects the whole file, so the plugin never runs
 * with silently missing limits.
 */
public record Settings(
        RuntimeMode runtimeMode,
        ConnectionGuardConfig connectionGuard,
        ProxyConfig proxy,
        AttackMode attackMode,
        FrameGuardConfig frameGuard,
        PacketGuardConfig packetGuard,
        AntiBotConfig antiBot,
        AlertConfig alerts
) {
    public enum RuntimeMode {
        AUTO,
        NATIVE,
        PACKETEVENTS
    }

    /** The rate-limit keys packet-guard expects to find in config.yml. */
    public static final List<String> RATE_LIMIT_KEYS = List.of(
            "chat", "command", "command-suggestions", "custom-payload",
            "container-click", "container-button", "place-recipe", "recipe-book",
            "edit-book", "creative-slot", "use-item", "player-action", "player-command",
            "player-input", "interact", "movement", "vehicle", "swing", "keep-alive",
            "pong", "set-carried-item", "rename-item", "sign-update", "command-block",
            "structure-block", "beacon", "jigsaw", "client-command", "chat-ack",
            "chat-session", "resource-pack", "cookie", "client-information", "custom-query"
    );

    public static final Set<String> RATE_POLICY_KEYS;

    static {
        LinkedHashSet<String> keys = new LinkedHashSet<>(RATE_LIMIT_KEYS);
        keys.add("total");
        keys.add("frame-rate");
        keys.add("frame-bytes");
        RATE_POLICY_KEYS = Collections.unmodifiableSet(keys);
    }

    private static final CommandRulesConfig DEFAULT_COMMAND_RULES = new CommandRulesConfig(
            true,
            List.of(
                    "//calc", "//calculate", "//eval", "//evaluate", "//solve",
                    "/hd readtext", "/holo readtext", "/hologram readtext",
                    "/holograms readtext", "/holographicdisplays readtext",
                    "/pex promote", "/pex demote",
                    "/mv ^", "/mv help ^", "/mvhelp ^",
                    "/mv <", "/mv help <", "/mvhelp <",
                    "/$"
            ),
            List.of("//to", "//calc "),
            List.of("targetoffset", "for(", "^(")
    );

    private static final BuilderModeConfig DEFAULT_BUILDER_MODE = new BuilderModeConfig(
            true,
            "aegisps.builder",
            true,
            10,
            2,
            30,
            4.0
    );

    private static final BedrockProfileConfig DEFAULT_BEDROCK_PROFILE = new BedrockProfileConfig(
            true,
            true,
            Set.of(),
            2.0
    );

    private static final ItemGuardConfig DEFAULT_ITEM_GUARD = new ItemGuardConfig(
            true,
            ItemDecodePolicy.STRUCTURAL,
            4,
            1458,
            64,
            1800,
            256,
            16,
            8192,
            128,
            65536
    );

    public Settings {
        connectionGuard = java.util.Objects.requireNonNull(connectionGuard, "connectionGuard");
        proxy = java.util.Objects.requireNonNull(proxy, "proxy");
        attackMode = java.util.Objects.requireNonNull(attackMode, "attackMode");
        frameGuard = java.util.Objects.requireNonNull(frameGuard, "frameGuard");
        packetGuard = java.util.Objects.requireNonNull(packetGuard, "packetGuard");
        antiBot = java.util.Objects.requireNonNull(antiBot, "antiBot");
    }

    public static Settings load(FileConfiguration config) {
        Reader root = new Reader(config, "");
        RuntimeMode runtimeMode = switch (root.nonEmptyString("runtime-mode").toLowerCase(Locale.ROOT)) {
            case "auto" -> RuntimeMode.AUTO;
            case "native" -> RuntimeMode.NATIVE;
            case "packetevents" -> RuntimeMode.PACKETEVENTS;
            default -> throw new SettingsException(
                    "Configuration error: runtime-mode: expected auto, native or packetevents");
        };
        int ipv6Prefix = root.integerRange("connection-guard.ipv6-prefix-length", 1, 128);
        Set<String> whitelist = normalizeWhitelist(
                root.stringList("connection-guard.whitelist"), ipv6Prefix, "connection-guard.whitelist");

        Reader autoBlockSection = root.section("connection-guard.auto-block");
        int maxAutoBlockEntries = autoBlockSection.contains("max-entries")
                ? autoBlockSection.integerRange("max-entries", 100, 10_000_000)
                : 50_000;
        AutoBlockConfig autoBlock = new AutoBlockConfig(
                autoBlockSection.bool("enabled"),
                autoBlockSection.integerRange("violations", 1, 1_000_000),
                autoBlockSection.integerRange("window-seconds", 1, 86_400),
                autoBlockSection.integerRange("duration-seconds", 1, 31_536_000),
                autoBlockSection.bool("block-on-packet-violation"),
                maxAutoBlockEntries
        );

        ConnectionGuardConfig connection = new ConnectionGuardConfig(
                root.bool("connection-guard.enabled"),
                root.bool("connection-guard.behind-proxy"),
                whitelist,
                ipv6Prefix,
                root.integerRange("connection-guard.max-connections-per-ip", 0, 1_000_000),
                root.positiveDouble("connection-guard.handshake-rate-per-ip", 1e9),
                root.positiveDouble("connection-guard.handshake-burst-per-ip", 1e9, 1.0),
                root.integerRange("connection-guard.max-connections", 0, 10_000_000),
                root.positiveDouble("connection-guard.global-handshake-rate", 1e9),
                root.positiveDouble("connection-guard.global-handshake-burst", 1e9, 1.0),
                root.integerRange("connection-guard.max-tracked-ips", 100, 10_000_000),
                autoBlock
        );

        ProxyConfig proxy;
        if (root.has("proxy")) {
            Reader proxyReader = root.section("proxy");
            List<IpRange> trusted = new ArrayList<>();
            for (String entry : proxyReader.stringList("trusted-proxies")) {
                try {
                    trusted.add(IpRange.parse(entry));
                } catch (IllegalArgumentException e) {
                    throw new SettingsException("Configuration error: proxy.trusted-proxies: invalid IP or CIDR '"
                            + entry + "' (" + e.getMessage() + ")");
                }
            }
            proxy = new ProxyConfig(
                    proxyReader.bool("use-forwarded-address"),
                    List.copyOf(trusted)
            );
        } else {
            // Configs created before 2.6.0 have no proxy section. Forwarded client
            // addresses are used only when behind-proxy is also enabled.
            proxy = new ProxyConfig(true, List.of());
        }

        AttackMode attack = new AttackMode(
                root.bool("attack-mode.enabled"),
                root.integerRange("attack-mode.activation-threshold", 1, 10_000_000),
                root.integerRange("attack-mode.frame-drop-threshold", 1, 100_000_000),
                root.integerRange("attack-mode.window-seconds", 1, 86_400),
                root.integerRange("attack-mode.duration-seconds", 1, 86_400),
                root.bool("attack-mode.reject-new-connections")
        );

        AntiBotConfig antiBot;
        if (root.has("anti-bot")) {
            Reader bot = root.section("anti-bot");
            int maxStrikeEntries = bot.contains("max-strike-entries")
                    ? bot.integerRange("max-strike-entries", 100, 1_000_000)
                    : 50_000;
            antiBot = new AntiBotConfig(
                    bot.bool("enabled"),
                    bot.bool("adaptive-rate-limit"),
                    bot.decimalRange("min-rate-scale", 0.10, 1.0),
                    bot.positiveDouble("saturation-points", 1_000.0, 0.25),
                    bot.integerRange("recovery-seconds", 1, 3_600),
                    bot.bool("escalating-blocks"),
                    bot.decimalRange("escalation-multiplier", 1.0, 100.0),
                    bot.integerRange("max-block-seconds", 1, 31_536_000),
                    bot.integerRange("block-memory-seconds", 1, 31_536_000),
                    maxStrikeEntries
            );
            if (antiBot.enabled() && antiBot.escalatingBlocks()
                    && antiBot.maxBlockSeconds() < autoBlock.durationSeconds()) {
                throw new SettingsException("Configuration error: anti-bot.max-block-seconds: must be >= "
                        + "connection-guard.auto-block.duration-seconds ("
                        + autoBlock.durationSeconds() + ") when escalating-blocks is enabled");
            }
        } else {
            // Configs created before 2.5.0 have no anti-bot section. Keep them loading
            // with the bundled defaults and never cap below the configured base duration.
            antiBot = new AntiBotConfig(true, true, 0.25, 4.0, 30, true, 2.0,
                    Math.max(86_400, autoBlock.durationSeconds()), 86_400, 50_000);
        }

        int maxFrameBytes = root.integerRange("frame-guard.max-frame-bytes", 64, 2_097_152);
        int maxCompressedFrameBytes = root.contains("frame-guard.max-compressed-frame-bytes")
                ? root.integerRange("frame-guard.max-compressed-frame-bytes", 64, 2_097_152)
                : maxFrameBytes;
        FrameGuardConfig frames = new FrameGuardConfig(
                root.bool("frame-guard.enabled"),
                maxFrameBytes,
                maxCompressedFrameBytes,
                root.positiveDouble("frame-guard.frames-per-second", 1e9),
                root.positiveDouble("frame-guard.frame-burst", 1e9, 1.0),
                root.positiveDouble("frame-guard.bytes-per-second", 1e9),
                root.positiveDouble("frame-guard.byte-burst", 1e9, 1.0),
                root.positiveDouble("frame-guard.global-frames-per-second", 1e9),
                root.positiveDouble("frame-guard.global-frame-burst", 1e9, 1.0)
        );

        Reader ratesSection = root.section("packet-guard.rate-limits");
        Map<String, BucketSpec> limits = new LinkedHashMap<>();
        for (String key : RATE_LIMIT_KEYS) {
            if (!ratesSection.has(key)) {
                throw new SettingsException("Missing rate-limit section: packet-guard.rate-limits." + key);
            }
            limits.put(key, new BucketSpec(
                    ratesSection.positiveDouble(key + ".rate", 1e9),
                    ratesSection.positiveDouble(key + ".burst", 1e9, 1.0)
            ));
        }

        Reader payload = root.section("packet-guard.payload-limits");
        PayloadLimits payloadLimits = new PayloadLimits(
                payload.integerRange("chat-chars", 1, 1_000_000),
                payload.integerRange("command-chars", 1, 1_000_000),
                payload.integerRange("suggestion-chars", 1, 1_000_000),
                payload.integerRange("rename-chars", 1, 1_000_000),
                payload.integerRange("sign-line-chars", 1, 1_000_000),
                payload.integerRange("command-block-chars", 1, 1_000_000),
                payloadLimit(payload, "structure-name-chars", 128),
                payloadLimit(payload, "structure-metadata-chars", 128),
                payloadLimit(payload, "jigsaw-name-chars", 128),
                payloadLimit(payload, "jigsaw-target-chars", 128),
                payloadLimit(payload, "jigsaw-pool-chars", 128),
                payloadLimit(payload, "jigsaw-final-state-chars", 2048),
                payloadLimit(payload, "recipe-id-chars", 128),
                payloadLimit(payload, "cookie-key-chars", 128),
                payloadByteLimit(payload, "cookie-payload-bytes", 5120),
                payload.integerRange("book-pages", 1, 1_000),
                payload.integerRange("book-page-chars", 1, 1_000_000),
                payload.integerRange("book-total-chars", 1, 10_000_000),
                payload.integerRange("book-title-chars", 1, 1_000_000),
                payload.integerRange("container-click-slots", 1, 100_000),
                payload.integerRange("custom-payload-bytes", 0, 2_097_152),
                payload.integerRange("custom-payload-brand-chars", 1, 1_000_000),
                normalizeLowerSet(payload.stringList("blocked-custom-channels"))
        );

        Set<String> bypassPlayers = normalizeLowerSet(root.stringList("packet-guard.bypass-players"));
        String bypassPermission = root.nonEmptyString("packet-guard.bypass-permission");
        BucketSpec total = new BucketSpec(
                root.positiveDouble("packet-guard.total.rate", 1e9),
                root.positiveDouble("packet-guard.total.burst", 1e9, 1.0)
        );
        RateViolationConfig rateViolation;
        if (root.contains("packet-guard.violation-level")) {
            Reader violation = root.section("packet-guard.violation-level");
            int episodeSeconds = violation.contains("episode-seconds")
                    ? violation.integerRange("episode-seconds", 1, 3600)
                    : 1;
            int kickAt = violation.integerRange("kick-at", 1, 100);
            int decaySeconds = violation.integerRange("decay-seconds", 1, 3600);
            rateViolation = new RateViolationConfig(
                    violation.bool("enabled"),
                    kickAt,
                    episodeSeconds,
                    decaySeconds,
                    rateFamilyPolicies(violation, kickAt, episodeSeconds, decaySeconds)
            );
        } else {
            rateViolation = new RateViolationConfig(
                    true, 5, 1, 30, defaultRatePolicies(5, 1, 30));
        }
        CommandRulesConfig commandRules;
        if (root.contains("packet-guard.command-rules")) {
            Reader rules = root.section("packet-guard.command-rules");
            commandRules = new CommandRulesConfig(
                    rules.bool("enabled"),
                    normalizeCommandPrefixes(
                            rules.stringList("blocked-command-prefixes"),
                            "packet-guard.command-rules.blocked-command-prefixes"),
                    normalizeTabPatterns(
                            rules.stringList("blocked-tab-prefixes"),
                            "packet-guard.command-rules.blocked-tab-prefixes"),
                    normalizeTabPatterns(
                            rules.stringList("blocked-tab-substrings"),
                            "packet-guard.command-rules.blocked-tab-substrings")
            );
        } else {
            commandRules = DEFAULT_COMMAND_RULES;
        }
        BuilderModeConfig builderMode;
        if (root.contains("packet-guard.builder-mode")) {
            Reader builder = root.section("packet-guard.builder-mode");
            builderMode = new BuilderModeConfig(
                    builder.bool("enabled"),
                    builder.nonEmptyString("permission"),
                    builder.bool("auto-detect"),
                    builder.integerRange("place-threshold", 1, 1000),
                    builder.integerRange("window-seconds", 1, 3600),
                    builder.integerRange("idle-seconds", 1, 3600),
                    builder.positiveDouble("rate-multiplier", 20.0, 1.0)
            );
        } else {
            builderMode = DEFAULT_BUILDER_MODE;
        }
        BedrockProfileConfig bedrockProfile;
        if (root.contains("packet-guard.bedrock-profile")) {
            Reader bedrock = root.section("packet-guard.bedrock-profile");
            bedrockProfile = new BedrockProfileConfig(
                    bedrock.bool("enabled"),
                    bedrock.bool("detect-floodgate"),
                    normalizeLowerSet(bedrock.stringList("players")),
                    bedrock.positiveDouble("rate-multiplier", 5.0, 1.0)
            );
        } else {
            bedrockProfile = DEFAULT_BEDROCK_PROFILE;
        }
        ItemGuardConfig itemGuard;
        if (root.contains("packet-guard.item-guard")) {
            Reader item = root.section("packet-guard.item-guard");
            itemGuard = new ItemGuardConfig(
                    item.bool("enabled"),
                    itemDecodePolicy(item),
                    item.integerRange("max-item-depth", 1, 64),
                    item.integerRange("max-items-per-packet", 1, 100_000),
                    item.integerRange("max-nbt-depth", 1, 512),
                    item.integerRange("max-nbt-elements-per-packet", 1, 1_000_000),
                    item.integerRange("max-list-array-elements", 1, 100_000),
                    item.integerRange("max-profile-properties", 0, 1_000),
                    item.integerRange("max-profile-bytes", 0, 1_048_576),
                    item.integerRange("max-components-per-item", 0, 1_000),
                    item.integerRange("max-item-packet-bytes", 64, 2_097_152)
            );
        } else {
            itemGuard = DEFAULT_ITEM_GUARD;
        }
        PacketGuardConfig packets = new PacketGuardConfig(
                root.bool("packet-guard.enabled"),
                bypassPermission,
                bypassPlayers,
                root.integerRange("packet-guard.debug-log-max-packets", 1, 1_000_000),
                total,
                Collections.unmodifiableMap(limits),
                payloadLimits,
                rateViolation,
                commandRules,
                builderMode,
                bedrockProfile,
                itemGuard
        );

        double alertCooldown = root.decimalRange("alerts.cooldown-seconds", 0.0, 3_600.0);
        String alertWebhookUrl = "";
        if (root.contains("alerts.webhook-url")) {
            alertWebhookUrl = root.text("alerts.webhook-url");
            if (!alertWebhookUrl.isEmpty() && !isHttpUrl(alertWebhookUrl)) {
                throw new SettingsException(
                        "Invalid alerts.webhook-url: expected an http:// or https:// URL");
            }
        }
        boolean alertHistoryEnabled = true;
        int alertHistoryRetentionDays = 14;
        int alertHistoryMaxEntries = 5000;
        if (root.contains("alerts.history")) {
            Reader history = root.section("alerts.history");
            alertHistoryEnabled = history.bool("enabled");
            alertHistoryRetentionDays = history.integerRange("retention-days", 1, 3650);
            alertHistoryMaxEntries = history.integerRange("max-entries", 100, 100_000);
        }
        AlertConfig alerts = new AlertConfig(
                alertCooldown,
                alertWebhookUrl,
                alertHistoryEnabled,
                alertHistoryRetentionDays,
                alertHistoryMaxEntries
        );
        return new Settings(runtimeMode, connection, proxy, attack, frames, packets, antiBot, alerts);
    }

    private static boolean isHttpUrl(String value) {
        try {
            URI uri = new URI(value);
            String scheme = uri.getScheme();
            if (scheme == null
                    || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                return false;
            }
            return uri.getHost() != null && !uri.getHost().isBlank();
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private static ItemDecodePolicy itemDecodePolicy(Reader item) {
        String raw = item.nonEmptyString("item-decoding-policy");
        try {
            return ItemDecodePolicy.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new SettingsException("Configuration error: "
                    + "packet-guard.item-guard.item-decoding-policy: expected structural, creative or all");
        }
    }

    private static Map<String, RateFamilyPolicy> defaultRatePolicies(
            int kickAt,
            int episodeSeconds,
            int decaySeconds
    ) {
        RateFamilyPolicy base = new RateFamilyPolicy(
                true, RateAction.DROP, 1, 1, kickAt, episodeSeconds, decaySeconds, "");
        LinkedHashMap<String, RateFamilyPolicy> policies = new LinkedHashMap<>();
        for (String family : RATE_POLICY_KEYS) {
            policies.put(family, base);
        }
        return Collections.unmodifiableMap(policies);
    }

    private static Map<String, RateFamilyPolicy> rateFamilyPolicies(
            Reader violation,
            int kickAt,
            int episodeSeconds,
            int decaySeconds
    ) {
        LinkedHashMap<String, RateFamilyPolicy> policies = new LinkedHashMap<>();
        RateFamilyPolicy base = new RateFamilyPolicy(
                true, RateAction.DROP, 1, 1, kickAt, episodeSeconds, decaySeconds, "");
        for (String family : RATE_POLICY_KEYS) {
            policies.put(family, base);
        }
        if (!violation.contains("family-policies")) {
            return Collections.unmodifiableMap(policies);
        }
        Reader families = violation.section("family-policies");
        for (String family : families.keys()) {
            if (!RATE_POLICY_KEYS.contains(family)) {
                throw new SettingsException("Configuration error: packet-guard.violation-level."
                        + "family-policies." + family + ": unknown rate family");
            }
            Reader override = families.section(family);
            RateFamilyPolicy inherited = policies.get(family);
            String path = "packet-guard.violation-level.family-policies." + family;
            Set<String> allowedFields = Set.of(
                    "enabled", "action", "weight", "min-vl", "max-vl",
                    "episode-seconds", "decay-seconds", "punish-command");
            for (String field : override.keys()) {
                if (!allowedFields.contains(field)) {
                    throw new SettingsException("Configuration error: " + path + "." + field
                            + ": unknown policy field");
                }
            }
            boolean enabled = override.contains("enabled")
                    ? override.bool("enabled") : inherited.enabled();
            RateAction action = override.contains("action")
                    ? parseRateAction(override.nonEmptyString("action"), path + ".action")
                    : inherited.action();
            int weight = override.contains("weight")
                    ? override.integerRange("weight", 1, 100) : inherited.weight();
            int minVl = override.contains("min-vl")
                    ? override.integerRange("min-vl", 0, 100) : inherited.minVl();
            int maxVl = override.contains("max-vl")
                    ? override.integerRange("max-vl", 1, 100) : inherited.maxVl();
            if (minVl > maxVl) {
                throw new SettingsException("Configuration error: " + path
                        + ": min-vl (" + minVl + ") must be <= max-vl (" + maxVl + ")");
            }
            int episode = override.contains("episode-seconds")
                    ? override.integerRange("episode-seconds", 1, 3600)
                    : inherited.episodeSeconds();
            int decay = override.contains("decay-seconds")
                    ? override.integerRange("decay-seconds", 1, 3600)
                    : inherited.decaySeconds();
            String punish = override.contains("punish-command")
                    ? validatePunishCommand(override.text("punish-command"), path + ".punish-command")
                    : inherited.punishCommand();
            policies.put(family, new RateFamilyPolicy(
                    enabled, action, weight, minVl, maxVl, episode, decay, punish));
        }
        return Collections.unmodifiableMap(policies);
    }

    private static RateAction parseRateAction(String value, String path) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "drop" -> RateAction.DROP;
            case "kick" -> RateAction.KICK;
            default -> throw new SettingsException("Configuration error: " + path
                    + ": allowed values are drop or kick, got " + value);
        };
    }

    private static String validatePunishCommand(String value, String path) {
        String command = value == null ? "" : value.strip();
        if (command.length() > 512) {
            throw new SettingsException("Configuration error: " + path
                    + ": command must be at most 512 characters");
        }
        if (command.indexOf('\n') >= 0 || command.indexOf('\r') >= 0) {
            throw new SettingsException("Configuration error: " + path
                    + ": command must be a single line");
        }
        return command;
    }

    private static List<String> normalizeCommandPrefixes(List<String> raw, String path) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String value : raw) {
            String normalized = CommandText.normalizeCommand(value);
            if (normalized.isEmpty()) {
                throw new SettingsException("Configuration error: " + path
                        + ": rule must not be blank");
            }
            result.add(normalized);
        }
        return List.copyOf(result);
    }

    private static List<String> normalizeTabPatterns(List<String> raw, String path) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String value : raw) {
            if (value.isBlank()) {
                throw new SettingsException("Configuration error: " + path
                        + ": rule must not be blank");
            }
            result.add(CommandText.normalizeTabPattern(value));
        }
        return List.copyOf(result);
    }

    private static int payloadLimit(Reader payload, String key, int fallback) {
        return payload.contains(key)
                ? payload.integerRange(key, 1, 1_000_000)
                : fallback;
    }

    private static int payloadByteLimit(Reader payload, String key, int fallback) {
        return payload.contains(key)
                ? payload.integerRange(key, 0, 2_097_152)
                : fallback;
    }

    private static Set<String> normalizeWhitelist(List<String> raw, int ipv6Prefix, String path) {
        Set<String> normalized = new LinkedHashSet<>();
        for (String entry : raw) {
            String value = entry.trim();
            if (value.equals("*")) {
                normalized.add("*");
                continue;
            }
            String key = IpUtils.parseLiteralKey(value, ipv6Prefix);
            if (key == null) {
                throw new SettingsException("Invalid IP in " + path + ": '" + entry
                        + "' (expected a bare IPv4/IPv6 literal; IPv6 is grouped by the configured prefix)");
            }
            normalized.add(key);
        }
        return Collections.unmodifiableSet(normalized);
    }

    private static Set<String> normalizeLowerSet(List<String> raw) {
        Set<String> normalized = new LinkedHashSet<>();
        for (String entry : raw) {
            String value = entry.trim().toLowerCase(Locale.ROOT);
            if (!value.isEmpty()) {
                normalized.add(value);
            }
        }
        return Collections.unmodifiableSet(normalized);
    }

    public record BucketSpec(double rate, double burst) {
    }

    public record AutoBlockConfig(
            boolean enabled,
            int violations,
            int windowSeconds,
            int durationSeconds,
            boolean blockOnPacketViolation,
            int maxEntries
    ) {
    }

    public record ConnectionGuardConfig(
            boolean enabled,
            boolean behindProxy,
            Set<String> whitelist,
            int ipv6PrefixLength,
            int maxConnectionsPerIp,
            double handshakeRatePerIp,
            double handshakeBurstPerIp,
            int maxConnections,
            double globalHandshakeRate,
            double globalHandshakeBurst,
            int maxTrackedIps,
            AutoBlockConfig autoBlock
    ) {
    }

    public record AttackMode(
            boolean enabled,
            int activationThreshold,
            int frameDropThreshold,
            int windowSeconds,
            int durationSeconds,
            boolean rejectNewConnections
    ) {
    }

    /**
     * Adaptive anti-bot layer. The adaptive rate scale is shared by both runtimes
     * and tightens per-IP handshake and per-session frame/byte/packet budgets under
     * pressure; escalating blocks lengthen auto-blocks for repeat offenders.
     */
    public record AntiBotConfig(
            boolean enabled,
            boolean adaptiveRateLimit,
            double minRateScale,
            double saturationPoints,
            int recoverySeconds,
            boolean escalatingBlocks,
            double escalationMultiplier,
            int maxBlockSeconds,
            int blockMemorySeconds,
            int maxStrikeEntries
    ) {
    }

    public record AlertConfig(
            double cooldownSeconds,
            String webhookUrl,
            boolean historyEnabled,
            int historyRetentionDays,
            int historyMaxEntries
    ) {
    }

    /**
     * Proxy-aware client identity. Forwarded addresses are taken from the
     * server's own forwarding integration after login (Velocity modern or
     * BungeeCord-compatible) and are used only when behind-proxy is enabled.
     */
    public record ProxyConfig(
            boolean useForwardedAddress,
            List<IpRange> trustedProxies
    ) {
        public ProxyConfig {
            trustedProxies = List.copyOf(java.util.Objects.requireNonNull(trustedProxies, "trustedProxies"));
        }
    }

    public record FrameGuardConfig(
            boolean enabled,
            int maxFrameBytes,
            int maxCompressedFrameBytes,
            double framesPerSecond,
            double frameBurst,
            double bytesPerSecond,
            double byteBurst,
            double globalFramesPerSecond,
            double globalFrameBurst
    ) {
    }

    public record PacketGuardConfig(
            boolean enabled,
            String bypassPermission,
            Set<String> bypassPlayers,
            int debugLogMaxPackets,
            BucketSpec total,
            Map<String, BucketSpec> rateLimits,
            PayloadLimits payloadLimits,
            RateViolationConfig rateViolation,
            CommandRulesConfig commandRules,
            BuilderModeConfig builderMode,
            BedrockProfileConfig bedrockProfile,
            ItemGuardConfig itemGuard
    ) {
    }

    public enum ItemDecodePolicy {
        STRUCTURAL,
        CREATIVE,
        ALL
    }

    public record ItemGuardConfig(
            boolean enabled,
            ItemDecodePolicy decodingPolicy,
            int maxItemDepth,
            int maxItemsPerPacket,
            int maxNbtDepth,
            int maxNbtElementsPerPacket,
            int maxListArrayElements,
            int maxProfileProperties,
            int maxProfileBytes,
            int maxComponentsPerItem,
            int maxItemPacketBytes
    ) {
    }

    public record RateViolationConfig(
            boolean enabled,
            int kickAt,
            int episodeSeconds,
            int decaySeconds,
            Map<String, RateFamilyPolicy> familyPolicies
    ) {
    }

    public enum RateAction {
        DROP,
        KICK
    }

    public record RateFamilyPolicy(
            boolean enabled,
            RateAction action,
            int weight,
            int minVl,
            int maxVl,
            int episodeSeconds,
            int decaySeconds,
            String punishCommand
    ) {
    }

    public record CommandRulesConfig(
            boolean enabled,
            List<String> blockedCommandPrefixes,
            List<String> blockedTabPrefixes,
            List<String> blockedTabSubstrings
    ) {
    }

    public record BuilderModeConfig(
            boolean enabled,
            String permission,
            boolean autoDetect,
            int placeThreshold,
            int windowSeconds,
            int idleSeconds,
            double rateMultiplier
    ) {
    }

    public record BedrockProfileConfig(
            boolean enabled,
            boolean detectFloodgate,
            Set<String> players,
            double rateMultiplier
    ) {
    }

    public record PayloadLimits(
            int chatChars,
            int commandChars,
            int suggestionChars,
            int renameChars,
            int signLineChars,
            int commandBlockChars,
            int structureNameChars,
            int structureMetadataChars,
            int jigsawNameChars,
            int jigsawTargetChars,
            int jigsawPoolChars,
            int jigsawFinalStateChars,
            int recipeIdChars,
            int cookieKeyChars,
            int cookiePayloadBytes,
            int bookPages,
            int bookPageChars,
            int bookTotalChars,
            int bookTitleChars,
            int containerClickSlots,
            int customPayloadBytes,
            int customPayloadBrandChars,
            Set<String> blockedCustomChannels
    ) {
    }

    public static final class SettingsException extends RuntimeException {
        public SettingsException(String message) {
            super(message);
        }

        public SettingsException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Path-aware reader with explicit type checks. Errors contain the full YAML
     * path so a misconfiguration can be fixed without reading the source.
     */
    private static final class Reader {
        private final ConfigurationSection section;
        private final String prefix;

        private Reader(ConfigurationSection section, String prefix) {
            this.section = section;
            this.prefix = prefix;
        }

        private Object raw(String key) {
            Object value;
            try {
                value = section.get(key);
            } catch (RuntimeException e) {
                throw error(key, "failed to read the value (" + e.getMessage() + ")");
            }
            if (value == null) {
                throw error(key, "key is missing");
            }
            return value;
        }

        boolean has(String key) {
            return section.isConfigurationSection(key);
        }

        boolean contains(String key) {
            return section.contains(key);
        }

        Set<String> keys() {
            return section.getKeys(false);
        }

        Reader section(String key) {
            Object value = raw(key);
            if (!(value instanceof ConfigurationSection child)) {
                throw error(key, "expected a section");
            }
            return new Reader(child, prefix + key + ".");
        }

        boolean bool(String key) {
            Object value = raw(key);
            if (!(value instanceof Boolean flag)) {
                throw error(key, "expected true or false");
            }
            return flag;
        }

        int integerRange(String key, int min, int max) {
            Object value = raw(key);
            if (!(value instanceof Number number)
                    || (number instanceof Double d && (!Double.isFinite(d) || d != Math.rint(d)))
                    || (number instanceof Float f && (!Float.isFinite(f) || f != Math.rint(f)))) {
                throw error(key, "expected an integer");
            }
            long asLong = number.longValue();
            if (asLong < Integer.MIN_VALUE || asLong > Integer.MAX_VALUE) {
                throw error(key, "integer is outside the supported range");
            }
            int result = (int) asLong;
            if (result < min || result > max) {
                throw error(key, "allowed range: " + min + ".." + max + ", got " + result);
            }
            return result;
        }

        double positiveDouble(String key, double max) {
            return positiveDouble(key, max, 0.0);
        }

        double positiveDouble(String key, double max, double minInclusive) {
            double value = decimal(key);
            if (value > max || value < minInclusive || (minInclusive > 0.0 && value == 0.0)) {
                throw error(key, "allowed range: " + (minInclusive > 0.0 ? ">= " + minInclusive : "> 0")
                        + " and <= " + max + ", got " + value);
            }
            if (minInclusive == 0.0 && value <= 0.0) {
                throw error(key, "expected a number > 0, got " + value);
            }
            return value;
        }

        double decimalRange(String key, double min, double max) {
            double value = decimal(key);
            if (value < min || value > max) {
                throw error(key, "allowed range: " + min + ".." + max + ", got " + value);
            }
            return value;
        }

        private double decimal(String key) {
            Object value = raw(key);
            if (!(value instanceof Number number)) {
                throw error(key, "expected a number");
            }
            double result = number.doubleValue();
            if (!Double.isFinite(result)) {
                throw error(key, "number must be finite");
            }
            return result;
        }

        String nonEmptyString(String key) {
            Object value = raw(key);
            if (!(value instanceof String text) || text.isBlank()) {
                throw error(key, "expected a non-empty string");
            }
            return text.trim();
        }

        String text(String key) {
            Object value = raw(key);
            if (!(value instanceof String text)) {
                throw error(key, "expected a string");
            }
            return text.trim();
        }

        List<String> stringList(String key) {
            Object value = raw(key);
            if (!(value instanceof List<?> list)) {
                throw error(key, "expected a list of strings");
            }
            List<String> result = new ArrayList<>(list.size());
            for (Object item : list) {
                if (!(item instanceof String text)) {
                    throw error(key, "list items must be strings");
                }
                result.add(text);
            }
            return result;
        }

        private SettingsException error(String key, String reason) {
            return new SettingsException("Configuration error: " + prefix + key + ": " + reason);
        }
    }
}
