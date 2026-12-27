package dev.aegisps;

import dev.aegisps.config.Settings;
import dev.aegisps.compat.CompatBootstrap;
import dev.aegisps.log.PacketDebugLogger;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.logging.Level;

/**
 * Cross-platform entry point. Paper 1.21.1 uses the validated native Netty
 * runtime; every other supported server uses the PacketEvents compatibility
 * runtime. Native classes are only loaded when that backend is selected.
 */
public final class AegisPacketShieldPlugin extends JavaPlugin {
    private RuntimeHandle handle;
    private PacketDebugLogger debugLogger;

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
                    || (requested == Settings.RuntimeMode.AUTO && PlatformSupport.isPaper1211());
            RuntimeHandle started = null;
            if (nativeWanted) {
                try {
                    started = NativeBootstrap.start(this, settings, debugLogger);
                } catch (Throwable nativeFailure) {
                    if (requested == Settings.RuntimeMode.NATIVE) {
                        throw nativeFailure;
                    }
                    getLogger().log(Level.WARNING, "Native Paper 1.21.1 runtime is unavailable; "
                            + "trying PacketEvents compatibility mode. Reason: " + nativeFailure.getMessage());
                }
            }
            if (started == null) {
                if (!PlatformSupport.hasPacketEvents()) {
                    throw new IllegalStateException("PacketEvents is not installed. It is required for "
                            + "runtime-mode=" + requested.name().toLowerCase()
                            + " on " + PlatformSupport.serverName() + " " + PlatformSupport.serverVersion()
                            + ". Install PacketEvents 2.x or run Paper 1.21.1 with runtime-mode=auto/native.");
                }
                started = CompatBootstrap.start(this, settings, debugLogger);
            }
            handle = started;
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

    private FileConfiguration loadConfig() throws IOException {
        File configFile = new File(getDataFolder(), "config.yml");
        try (Reader reader = Files.newBufferedReader(configFile.toPath(), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }

}
