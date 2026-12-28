package dev.aegisps.alert;

import dev.aegisps.AegisPacketShieldPlugin;
import dev.aegisps.config.MessageService;
import dev.aegisps.util.ServerScheduling;
import net.kyori.adventure.text.Component;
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

/**
 * Rate-limited staff alerts. Alerts are formatted and broadcast on the main
 * thread; suppressed counts are folded into the next delivered alert.
 */
public final class AlertService {
    private final AegisPacketShieldPlugin plugin;
    private final Supplier<MessageService> messages;
    private final File stateFile;
    private final Set<UUID> disabled = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, Cooldown> cooldowns = new ConcurrentHashMap<>();
    private final AtomicBoolean closed = new AtomicBoolean();

    public AlertService(AegisPacketShieldPlugin plugin, Supplier<MessageService> messages) {
        this.plugin = plugin;
        this.messages = messages;
        this.stateFile = new File(plugin.getDataFolder(), "alerts.yml");
        loadDisabled();
    }

    public boolean isReceiving(Player player) {
        return player.hasPermission("aegisps.alerts") && !disabled.contains(player.getUniqueId());
    }

    /**
     * @return true when alerts are enabled after the toggle
     */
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

    public void alert(String category, double cooldownSeconds, String messageKey, String... placeholders) {
        if (closed.get() || !plugin.isEnabled()) {
            return;
        }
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
            cooldown.nextAllowedNanos = now + Math.max(0L, (long) (cooldownSeconds * 1_000_000_000.0));
        }

        MessageService currentMessages = messages.get();
        Component component = currentMessages.prefixed(messageKey, placeholders);
        if (suppressed > 0) {
            component = component.append(Component.space())
                    .append(currentMessages.component("alert-suppressed", "count", Long.toString(suppressed)));
        }
        Component finalComponent = component;
        if (!plugin.isEnabled()) {
            return;
        }
        ServerScheduling.runGlobal(plugin, () -> dispatch(finalComponent));
    }

    private void dispatch(Component message) {
        if (closed.get()) {
            return;
        }
        boolean delivered = false;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (isReceiving(player)) {
                delivered |= ServerScheduling.runForPlayer(plugin, player, () -> {
                    if (!closed.get() && isReceiving(player)) {
                        player.sendMessage(message);
                    }
                });
            }
        }
        if (!delivered) {
            Bukkit.getConsoleSender().sendMessage(message);
        }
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
        closed.set(true);
    }

    private static final class Cooldown {
        private long nextAllowedNanos = Long.MIN_VALUE;
        private long suppressed;
    }
}
