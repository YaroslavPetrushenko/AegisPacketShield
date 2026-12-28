package dev.aegisps.compat;

import dev.aegisps.AegisPacketShieldPlugin;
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

/** Legacy-chat counterpart of the native staff alert service. */
public final class CompatAlertService {
    private final AegisPacketShieldPlugin plugin;
    private final Supplier<LegacyMessages> messages;
    private final File stateFile;
    private final Set<UUID> disabled = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, Cooldown> cooldowns = new ConcurrentHashMap<>();
    private final AtomicBoolean closed = new AtomicBoolean();

    public CompatAlertService(AegisPacketShieldPlugin plugin, Supplier<LegacyMessages> messages) {
        this.plugin = plugin;
        this.messages = messages;
        this.stateFile = new File(plugin.getDataFolder(), "alerts.yml");
        loadDisabled();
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
            cooldown.nextAllowedNanos = now + Math.max(1L, (long) (cooldownSeconds * 1_000_000_000.0));
        }
        LegacyMessages current = messages.get();
        String text = current.prefixed(messageKey, placeholders);
        if (suppressed > 0) {
            text += " " + current.component("alert-suppressed", "count", Long.toString(suppressed));
        }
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
        closed.set(true);
    }

    private static final class Cooldown {
        private long nextAllowedNanos = Long.MIN_VALUE;
        private long suppressed;
    }
}
