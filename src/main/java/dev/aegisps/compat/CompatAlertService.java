package dev.aegisps.compat;

import dev.aegisps.AegisPacketShieldPlugin;
import dev.aegisps.alert.AlertHistory;
import dev.aegisps.alert.AlertJournal;
import dev.aegisps.config.Settings;
import dev.aegisps.util.ServerScheduling;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.Objects;

/** Legacy-chat counterpart of the native staff alert service. */
public final class CompatAlertService {
    private final AegisPacketShieldPlugin plugin;
    private final Supplier<LegacyMessages> messages;
    private final File stateFile;
    private final AlertJournal journal;
    private final Set<UUID> disabled = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, Cooldown> cooldowns = new ConcurrentHashMap<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile Settings.AlertConfig config;

    public CompatAlertService(
            AegisPacketShieldPlugin plugin,
            Supplier<LegacyMessages> messages,
            Settings.AlertConfig config
    ) {
        this.plugin = plugin;
        this.messages = messages;
        this.config = Objects.requireNonNull(config, "config");
        this.journal = new AlertJournal(plugin.getLogger(), plugin.getDataFolder(), config);
        this.stateFile = new File(plugin.getDataFolder(), "alerts.yml");
        loadDisabled();
    }

    public void configure(Settings.AlertConfig newConfig) {
        this.config = Objects.requireNonNull(newConfig, "newConfig");
        journal.configure(newConfig);
    }

    public AlertHistory history() {
        return journal.history();
    }

    public boolean isReceiving(Player player) {
        return player.hasPermission("aegisps.alerts") && !disabled.contains(player.getUniqueId());
    }

    public boolean toggle(Player player) {
        boolean enabledNow;
        if (disabled.remove(player.getUniqueId())) {
            enabledNow = true;
        } else {
            disabled.add(player.getUniqueId());
            enabledNow = false;
        }
        saveDisabled();
        return enabledNow;
    }

    public void alert(String category, String messageKey, String... placeholders) {
        if (closed.get() || !plugin.isEnabled()) {
            return;
        }
        Settings.AlertConfig currentConfig = config;
        long now = System.nanoTime();
        Cooldown cooldown = cooldowns.computeIfAbsent(category, ignored -> new Cooldown());
        long suppressed;
        synchronized (cooldown) {
            if (now < cooldown.nextAllowedNanos) {
                cooldown.suppressed++;
                return;
            }
            suppressed = cooldown.suppressed;
            cooldown.suppressed = 0;
            cooldown.nextAllowedNanos = now
                    + Math.max(0L, (long) (currentConfig.cooldownSeconds() * 1_000_000_000.0));
        }
        LegacyMessages current = messages.get();
        String text = current.prefixed(messageKey, placeholders);
        String plain = current.plainPrefixed(messageKey, placeholders);
        if (suppressed > 0) {
            text += " " + current.component("alert-suppressed", "count", Long.toString(suppressed));
            plain += " " + current.plainComponent("alert-suppressed", "count", Long.toString(suppressed));
        }
        journal.record(category, plain);
        String finalText = text;
        ServerScheduling.runGlobal(plugin, () -> {
            if (closed.get()) {
                return;
            }
            boolean delivered = false;
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (isReceiving(player)) {
                    delivered |= ServerScheduling.runForPlayer(plugin, player, () -> {
                        if (!closed.get() && isReceiving(player)) {
                            player.sendMessage(finalText);
                        }
                    });
                }
            }
            if (!delivered) {
                Bukkit.getConsoleSender().sendMessage(finalText);
            }
        });
    }

    private void loadDisabled() {
        disabled.clear();
        if (!stateFile.isFile()) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(stateFile.toPath(), StandardCharsets.UTF_8)) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(reader);
            for (String value : yaml.getStringList("disabled-alerts")) {
                try {
                    disabled.add(UUID.fromString(value));
                } catch (IllegalArgumentException ignored) {
                    // skip malformed entries
                }
            }
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "AegisPacketShield: failed to read alerts.yml", e);
        }
    }

    private void saveDisabled() {
        try {
            File parent = stateFile.getParentFile();
            if (parent != null && !parent.isDirectory()) {
                parent.mkdirs();
            }
            YamlConfiguration yaml = new YamlConfiguration();
            List<String> values = new ArrayList<>();
            for (UUID id : disabled) {
                values.add(id.toString());
            }
            yaml.set("disabled-alerts", values);
            yaml.save(stateFile);
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "AegisPacketShield: failed to save alerts.yml", e);
        }
    }

    public void close() {
        if (closed.compareAndSet(false, true)) {
            journal.close();
        }
    }

    private static final class Cooldown {
        private long nextAllowedNanos = Long.MIN_VALUE;
        private long suppressed;
    }
}
