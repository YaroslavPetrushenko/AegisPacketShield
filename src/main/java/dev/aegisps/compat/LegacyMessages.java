package dev.aegisps.compat;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dependency-free MiniMessage subset for the PacketEvents compatibility runtime.
 * It converts the bundled messages.yml markup into legacy section-sign strings
 * understood by Spigot, Bukkit and Paper clients without Adventure on the classpath.
 */
public final class LegacyMessages {
    private static final Map<String, String> TAGS = Map.ofEntries(
            Map.entry("black", "§0"), Map.entry("dark_blue", "§1"), Map.entry("dark_green", "§2"),
            Map.entry("dark_aqua", "§3"), Map.entry("dark_red", "§4"), Map.entry("dark_purple", "§5"),
            Map.entry("gold", "§6"), Map.entry("gray", "§7"), Map.entry("dark_gray", "§8"),
            Map.entry("blue", "§9"), Map.entry("green", "§a"), Map.entry("aqua", "§b"),
            Map.entry("red", "§c"), Map.entry("light_purple", "§d"), Map.entry("yellow", "§e"),
            Map.entry("white", "§f"), Map.entry("bold", "§l"), Map.entry("italic", "§o"),
            Map.entry("underlined", "§n"), Map.entry("strikethrough", "§m"), Map.entry("obfuscated", "§k"),
            Map.entry("reset", "§r")
    );
    private static final Pattern TAG = Pattern.compile("<([^<>]+)>");
    private static final Pattern HEX = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final Pattern GRADIENT = Pattern.compile("gradient:(#[0-9a-fA-F]{6})(?::#[0-9a-fA-F]{6})?");

    private final Map<String, String> messages;

    private LegacyMessages(Map<String, String> messages) {
        this.messages = Map.copyOf(messages);
    }

    public static LegacyMessages load(File file) throws IOException {
        YamlConfiguration defaults = loadClasspath("/messages.yml");
        YamlConfiguration user = new YamlConfiguration();
        if (file.isFile()) {
            try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
                user.load(reader);
            } catch (org.bukkit.configuration.InvalidConfigurationException e) {
                throw new IOException("Invalid YAML in " + file.getName() + ": " + e.getMessage(), e);
            }
        }
        Map<String, String> merged = new LinkedHashMap<>();
        copyStrings(defaults, merged);
        copyStrings(user, merged);
        return new LegacyMessages(merged);
    }

    private static YamlConfiguration loadClasspath(String resource) throws IOException {
        try (InputStream stream = LegacyMessages.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IOException("Bundled resource is missing: " + resource);
            }
            try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return YamlConfiguration.loadConfiguration(reader);
            }
        }
    }

    private static void copyStrings(ConfigurationSection source, Map<String, String> target) {
        for (String key : source.getKeys(true)) {
            if (source.isString(key)) {
                target.put(key, source.getString(key));
            }
        }
    }

    public String raw(String key) {
        return messages.getOrDefault(key, key);
    }

    /** Returns legacy-formatted text with the prefix prepended or inserted at &lt;prefix&gt;. */
    public String prefixed(String key, String... placeholders) {
        String template = raw(key);
        String text = apply(template, placeholders);
        if (!template.contains("<prefix>")) {
            text = messages.getOrDefault("prefix", "") + text;
        }
        return colorize(text);
    }

    /** Returns legacy-formatted text without automatically adding a prefix. */
    public String component(String key, String... placeholders) {
        return colorize(apply(raw(key), placeholders));
    }

    /** Returns plain, unformatted text for embedding in reasons, logs or filenames. */
    public String plain(String key, String... placeholders) {
        return component(key, placeholders).replaceAll("§.", "");
    }

    /** Returns plain text without MiniMessage/legacy markup and without the prefix. */
    public String plainComponent(String key, String... placeholders) {
        return TAG.matcher(apply(raw(key), placeholders)).replaceAll("");
    }

    /** Returns plain text with the prefix applied and all MiniMessage markup removed. */
    public String plainPrefixed(String key, String... placeholders) {
        String template = raw(key);
        String text = apply(template, placeholders);
        if (!template.contains("<prefix>")) {
            text = messages.getOrDefault("prefix", "") + text;
        } else {
            text = text.replace("<prefix>", messages.getOrDefault("prefix", ""));
        }
        return TAG.matcher(text).replaceAll("");
    }

    private String apply(String template, String... placeholders) {
        String text = template;
        if (placeholders != null) {
            if ((placeholders.length & 1) != 0) {
                throw new IllegalArgumentException("Placeholders must be key/value pairs");
            }
            for (int i = 0; i < placeholders.length; i += 2) {
                text = text.replace("<" + placeholders[i] + ">", placeholders[i + 1]);
            }
        }
        return text.replace("<prefix>", messages.getOrDefault("prefix", ""));
    }

    private static String colorize(String input) {
        Matcher matcher = TAG.matcher(input);
        StringBuilder out = new StringBuilder();
        int cursor = 0;
        while (matcher.find()) {
            out.append(input, cursor, matcher.start());
            cursor = matcher.end();
            String tag = matcher.group(1).trim();
            String lower = tag.toLowerCase(Locale.ROOT);
            if (lower.startsWith("/")) {
                out.append("§r");
            } else if (lower.startsWith("gradient:")) {
                Matcher gradient = GRADIENT.matcher(lower);
                out.append(gradient.matches() ? legacyHex(gradient.group(1)) : matcher.group());
            } else if (HEX.matcher(lower).matches()) {
                out.append(legacyHex(lower));
            } else {
                String replacement = TAGS.get(lower);
                out.append(replacement != null ? replacement : matcher.group());
            }
        }
        out.append(input, cursor, input.length());
        return out.toString();
    }

    private static String legacyHex(String hex) {
        StringBuilder out = new StringBuilder("§x");
        for (int i = 1; i < hex.length(); i++) {
            out.append('§').append(hex.charAt(i));
        }
        return out.toString();
    }
}
