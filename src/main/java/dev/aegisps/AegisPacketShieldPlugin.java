package dev.aegisps;

import dev.aegisps.command.AegisCommand;
import dev.aegisps.config.MessageService;
import dev.aegisps.config.Settings;
import dev.aegisps.guard.GuardRuntime;
import dev.aegisps.listener.PlayerConnectionListener;
import dev.aegisps.log.PacketDebugLogger;
import dev.aegisps.network.NetworkInjector;
import org.bukkit.command.PluginCommand;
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
 * AegisPacketShield entry point. Startup is fail-closed: if config validation or
 * Netty hook installation fails, the plugin disables itself instead of leaving
 * the server running unprotected.
 */
public final class AegisPacketShieldPlugin extends JavaPlugin {
    private GuardRuntime runtime;
    private NetworkInjector injector;
    private PacketDebugLogger debugLogger;
    private File configFile;
    private File messagesFile;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        configFile = new File(getDataFolder(), "config.yml");
        messagesFile = new File(getDataFolder(), "messages.yml");
        if (!messagesFile.isFile()) {
            saveResource("messages.yml", false);
        }
        debugLogger = new PacketDebugLogger(getLogger(), getDataFolder().toPath().resolve("logs"));
        debugLogger.start();
        try {
            Settings settings = Settings.load(loadConfig());
            MessageService messages = MessageService.load(messagesFile);
            runtime = new GuardRuntime(this, settings, messages, debugLogger);
            injector = new NetworkInjector(this, runtime);
            if (!injector.install()) {
                throw new IllegalStateException("Failed to install the Netty hook (see details above)");
            }
            getServer().getPluginManager().registerEvents(new PlayerConnectionListener(runtime), this);
            PluginCommand command = getCommand("aegisps");
            if (command == null) {
                throw new IllegalStateException("Command 'aegisps' is not declared in plugin.yml");
            }
            AegisCommand executor = new AegisCommand(this, runtime);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
            GuardRuntime activeRuntime = runtime;
            getServer().getScheduler().runTaskTimerAsynchronously(
                    this, activeRuntime::maintenance, 600L, 600L);

            getLogger().info("AegisPacketShield " + getPluginMeta().getVersion() + " enabled. "
                    + "connection-guard=" + (settings.connectionGuard().enabled()
                    && !settings.connectionGuard().behindProxy())
                    + ", frame-guard=" + settings.frameGuard().enabled()
                    + ", packet-guard=" + settings.packetGuard().enabled());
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
        GuardRuntime currentRuntime = runtime;
        NetworkInjector currentInjector = injector;
        PacketDebugLogger currentLogger = debugLogger;
        runtime = null;
        injector = null;
        debugLogger = null;
        try {
            if (currentRuntime != null) {
                currentRuntime.deactivate();
            }
        } catch (Throwable failure) {
            getLogger().log(Level.WARNING, "AegisPacketShield: failed to detach runtime handlers", failure);
        }
        try {
            if (currentInjector != null) {
                currentInjector.uninstall();
            }
        } catch (Throwable failure) {
            getLogger().log(Level.WARNING, "AegisPacketShield: failed to restore the Netty hook", failure);
        }
        try {
            if (currentRuntime != null) {
                currentRuntime.shutdown();
            }
        } catch (Throwable failure) {
            getLogger().log(Level.WARNING, "AegisPacketShield: failed to persist runtime data", failure);
        }
        try {
            if (currentLogger != null) {
                currentLogger.close();
            }
        } catch (Throwable failure) {
            getLogger().log(Level.WARNING, "AegisPacketShield: failed to close the debug logger", failure);
        }
    }

    private FileConfiguration loadConfig() throws IOException {
        try (Reader reader = Files.newBufferedReader(configFile.toPath(), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }

    /**
     * Validates config.yml and messages.yml first, then swaps both atomically
     * from the perspective of the command. On failure the old settings stay.
     */
    public void reloadAegis() throws Exception {
        Settings newSettings = Settings.load(loadConfig());
        MessageService newMessages = MessageService.load(messagesFile);
        if (runtime == null) {
            throw new IllegalStateException("AegisPacketShield is not initialized yet");
        }
        runtime.reload(newSettings, newMessages);
    }
}
