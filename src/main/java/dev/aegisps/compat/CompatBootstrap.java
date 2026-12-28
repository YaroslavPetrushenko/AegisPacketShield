package dev.aegisps.compat;

import com.github.retrooper.packetevents.PacketEvents;
import dev.aegisps.AegisPacketShieldPlugin;
import dev.aegisps.RuntimeHandle;
import dev.aegisps.config.Settings;
import dev.aegisps.log.PacketDebugLogger;
import dev.aegisps.util.ServerScheduling;
import org.bukkit.command.PluginCommand;

import java.io.File;

/** Starts the PacketEvents compatibility runtime and its command/listener. */
public final class CompatBootstrap implements RuntimeHandle {
    private final CompatRuntime runtime;
    private final ServerScheduling.TaskHandle maintenanceTask;

    private CompatBootstrap(CompatRuntime runtime, ServerScheduling.TaskHandle maintenanceTask) {
        this.runtime = runtime;
        this.maintenanceTask = maintenanceTask;
    }

    public static RuntimeHandle start(
            AegisPacketShieldPlugin plugin,
            Settings settings,
            PacketDebugLogger debugLogger
    ) throws Exception {
        if (PacketEvents.getAPI() == null) {
            throw new IllegalStateException("PacketEvents is installed but its API is not initialized. "
                    + "Check that PacketEvents loaded correctly and is version 2.x.");
        }
        LegacyMessages messages = LegacyMessages.load(new File(plugin.getDataFolder(), "messages.yml"));
        CompatRuntime runtime = new CompatRuntime(plugin, settings, messages, debugLogger);
        try {
            plugin.getServer().getPluginManager().registerEvents(new CompatListener(runtime), plugin);
            PluginCommand command = plugin.getCommand("aegisps");
            if (command == null) {
                throw new IllegalStateException("Command 'aegisps' is not declared in plugin.yml");
            }
            CompatCommand executor = new CompatCommand(plugin, runtime);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
            ServerScheduling.TaskHandle task = ServerScheduling.runAsyncTimer(
                    plugin, runtime::maintenance, 600L, 600L);
            plugin.getLogger().info("AegisPacketShield " + plugin.getDescription().getVersion()
                    + " initialized the PacketEvents compatibility runtime on "
                    + org.bukkit.Bukkit.getName() + " " + dev.aegisps.PlatformSupport.serverVersion()
                    + ". connection-guard=" + (settings.connectionGuard().enabled()
                    && !settings.connectionGuard().behindProxy())
                    + ", frame-guard=" + settings.frameGuard().enabled()
                    + ", packet-guard=" + settings.packetGuard().enabled());
            return new CompatBootstrap(runtime, task);
        } catch (Throwable failure) {
            try {
                runtime.deactivate();
            } catch (Throwable ignored) {
                // startup cleanup
            }
            try {
                runtime.shutdown();
            } catch (Throwable ignored) {
                // startup cleanup
            }
            if (failure instanceof Exception exception) {
                throw exception;
            }
            throw new IllegalStateException(failure);
        }
    }

    @Override
    public String modeName() {
        return "packetevents-compat";
    }

    @Override
    public void deactivate() {
        maintenanceTask.cancel();
        runtime.deactivate();
    }

    @Override
    public void shutdown() {
        runtime.shutdown();
    }
}
