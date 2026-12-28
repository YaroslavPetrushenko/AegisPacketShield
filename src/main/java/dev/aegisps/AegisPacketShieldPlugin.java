package dev.aegisps;

import dev.aegisps.api.AegisPacketShieldApi;
import dev.aegisps.config.Settings;
import dev.aegisps.compat.CompatBootstrap;
import dev.aegisps.gui.HistoryGui;
import dev.aegisps.log.PacketDebugLogger;
import dev.aegisps.util.ServerScheduling;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.logging.Level;

/**
 * Cross-platform entry point. Paper/Folia use the native Netty runtime; Spigot,
 * Purpur and Bukkit-based cores use the PacketEvents compatibility runtime.
 * Native classes are only loaded when that backend is selected.
 */
public final class AegisPacketShieldPlugin extends JavaPlugin {
    private RuntimeHandle handle;
    private PacketDebugLogger debugLogger;
    private AegisPacketShieldApi api;
    private HistoryGui historyGui;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        File messagesFile = new File(getDataFolder(), "messages.yml");
        if (!messagesFile.isFile()) {
            saveResource("messages.yml", false);
        }
        debugLogger = new PacketDebugLogger(getLogger(), getDataFolder().toPath().resolve("logs"));
        debugLogger.start();
        try {
            Settings settings = Settings.load(loadConfig());
            Settings.RuntimeMode requested = settings.runtimeMode();
            boolean nativeWanted = requested == Settings.RuntimeMode.NATIVE
                    || (requested == Settings.RuntimeMode.AUTO && PlatformSupport.supportsNativeRuntime());
            RuntimeHandle started = null;
            String nativeFailureReason = null;
            if (nativeWanted) {
                try {
                    started = NativeBootstrap.start(this, settings, debugLogger);
                } catch (Throwable nativeFailure) {
                    if (requested == Settings.RuntimeMode.NATIVE) {
                        throw nativeFailure;
                    }
                    nativeFailureReason = nativeFailure.getMessage();
                    getLogger().log(Level.WARNING, "Native Netty runtime is unavailable on "
                            + PlatformSupport.serverName() + " " + PlatformSupport.serverVersion() + "; "
                            + "trying PacketEvents compatibility mode. Reason: " + nativeFailure.getMessage());
                }
            }
            if (started == null) {
                if (!PlatformSupport.hasPacketEvents()) {
                    String where = PlatformSupport.serverName() + " " + PlatformSupport.serverVersion();
                    if (nativeWanted) {
                        throw new IllegalStateException("Native Netty runtime could not start on " + where
                                + (nativeFailureReason == null ? "" : " (" + nativeFailureReason + ")")
                                + " and PacketEvents is not installed. Install PacketEvents 2.x for the "
                                + "compatibility fallback or use a supported Paper/Folia build with runtime-mode=auto/native.");
                    }
                    throw new IllegalStateException("PacketEvents is not installed. It is required for "
                            + "runtime-mode=" + requested.name().toLowerCase() + " on " + where
                            + " (native runtime supports Paper/Folia 1.21.x/26.x without PacketEvents).");
                }
                started = CompatBootstrap.start(this, settings, debugLogger);
            }
            handle = started;
            api = new AegisApiImpl(this);
            getServer().getServicesManager().register(
                    AegisPacketShieldApi.class, api, this, ServicePriority.Normal);
            historyGui = new HistoryGui(this);
            getServer().getPluginManager().registerEvents(historyGui, this);
            getLogger().info("AegisPacketShield " + getDescription().getVersion()
                    + " enabled in " + handle.modeName() + " mode.");
        } catch (Throwable failure) {
            getLogger().log(Level.SEVERE, "AegisPacketShield failed to start: " + failure.getMessage(), failure);
            cleanup();
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        cleanup();
    }

    private void cleanup() {
        AegisPacketShieldApi currentApi = api;
        api = null;
        if (currentApi != null) {
            try {
                getServer().getServicesManager().unregister(AegisPacketShieldApi.class, currentApi);
            } catch (Throwable failure) {
                getLogger().log(Level.FINE, "AegisPacketShield: API service was already unregistered", failure);
            }
        }
        historyGui = null;
        RuntimeHandle current = handle;
        handle = null;
        if (current != null) {
            try {
                current.deactivate();
            } catch (Throwable failure) {
                getLogger().log(Level.WARNING, "AegisPacketShield: failed to detach runtime handlers", failure);
            }
            try {
                current.shutdown();
            } catch (Throwable failure) {
                getLogger().log(Level.WARNING, "AegisPacketShield: failed to persist runtime data", failure);
            }
        }
        PacketDebugLogger logger = debugLogger;
        debugLogger = null;
        if (logger != null) {
            try {
                logger.close();
            } catch (Throwable failure) {
                getLogger().log(Level.WARNING, "AegisPacketShield: failed to close the debug logger", failure);
            }
        }
    }

    /** Public service API (also registered with Bukkit's ServicesManager). */
    public AegisPacketShieldApi api() {
        return api;
    }

    RuntimeHandle currentRuntime() {
        return handle;
    }

    /** Opens the operator history GUI on the player's owning thread. */
    public void openHistoryGui(Player player) {
        HistoryGui gui = historyGui;
        if (gui != null && isEnabled()) {
            ServerScheduling.runForPlayer(this, player, () -> gui.open(player));
        }
    }

    private FileConfiguration loadConfig() throws IOException {
        File configFile = new File(getDataFolder(), "config.yml");
        try (Reader reader = Files.newBufferedReader(configFile.toPath(), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }

}
