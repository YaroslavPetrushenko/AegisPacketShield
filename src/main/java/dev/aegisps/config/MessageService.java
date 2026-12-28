package dev.aegisps.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Loads MiniMessage templates from messages.yml, falling back to the bundled
 * defaults for every key the administrator removed. Templates that contain
 * {@code <prefix>} get the configured prefix at that position; all other
 * templates passed to {@link #prefixed} get the prefix prepended.
 */
public final class MessageService {
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final Map<String, String> messages;
    private final String prefix;

    private MessageService(Map<String, String> messages) {
        this.messages = Map.copyOf(messages);
        this.prefix = this.messages.getOrDefault("prefix", "<bold>AegisPacketShield</bold> ");
    }

    public static MessageService load(File file) throws IOException {
        YamlConfiguration defaults = loadClasspath("/messages.yml");
        YamlConfiguration user = new YamlConfiguration();
        if (file.isFile()) {
            try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
                user.load(reader);
            } catch (InvalidConfigurationException e) {
                throw new IOException("Invalid YAML in " + file.getName() + ": " + e.getMessage(), e);
            }
        }
        Map<String, String> merged = new LinkedHashMap<>();
        copyStrings(defaults, merged);
        copyStrings(user, merged);
        return new MessageService(merged);
    }

    private static YamlConfiguration loadClasspath(String resource) throws IOException {
        try (InputStream stream = MessageService.class.getResourceAsStream(resource)) {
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

    public String format(String key, String... placeholders) {
        return apply(raw(key), placeholders);
    }

    /** Returns a parsed component with the prefix prepended or inserted at {@code <prefix>}. */
    public Component prefixed(String key, String... placeholders) {
        String template = raw(key);
        String text = apply(template, placeholders);
        if (!template.contains("<prefix>")) {
            text = messages.getOrDefault("prefix", "") + text;
        } else {
            text = text.replace("<prefix>", messages.getOrDefault("prefix", ""));
        }
        return MINI_MESSAGE.deserialize(text);
    }

    /** Returns a parsed component without adding a prefix (used for kick screens). */
    public Component component(String key, String... placeholders) {
        return MINI_MESSAGE.deserialize(apply(raw(key), placeholders));
    }

    /** Returns plain text without MiniMessage markup or the prefix. */
    public String plainComponent(String key, String... placeholders) {
        return MINI_MESSAGE.stripTags(apply(raw(key), placeholders));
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
        return MINI_MESSAGE.stripTags(text);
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
        return text;
    }

    /** Convenience factory for tests or embedding. */
    public static MessageService of(Map<String, String> values) {
        return new MessageService(new HashMap<>(values));
    }
}
