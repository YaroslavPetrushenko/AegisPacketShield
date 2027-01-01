package dev.aegisps.compat;

import com.github.retrooper.packetevents.PacketEvents;
import dev.aegisps.AegisPacketShieldPlugin;
import dev.aegisps.RuntimeHandle;
import dev.aegisps.api.AntiBotStatus;
import dev.aegisps.api.BlocklistStatus;
import dev.aegisps.api.BedrockStatus;
import dev.aegisps.api.BuilderStatus;
import dev.aegisps.api.ProxyStatus;
import dev.aegisps.api.ViolationRecord;
import dev.aegisps.config.Settings;
import dev.aegisps.guard.GuardMetrics;
import dev.aegisps.guard.IpBlockStore;
import dev.aegisps.log.PacketDebugLogger;
import dev.aegisps.util.ServerScheduling;
import org.bukkit.command.PluginCommand;

import java.io.File;
import java.util.List;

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
    public boolean isActive() {
        return runtime.isActive();
    }

    @Override
    public GuardMetrics metrics() {
        return runtime.metrics();
    }

    @Override
    public int sessionCount() {
        return runtime.sessionCount();
    }

    @Override
    public int ipv6PrefixLength() {
        return runtime.settings().connectionGuard().ipv6PrefixLength();
    }

    @Override
    public List<ViolationRecord> recentViolations(int limit) {
        return runtime.recentViolations(limit);
    }

    @Override
    public List<IpBlockStore.BlockEntry> blockedIps() {
        return runtime.blockedIps();
    }

    @Override
    public BlocklistStatus blocklistStatus() {
        return runtime.blocklistStatus();
    }

    @Override
    public boolean isBlocked(String ipKey) {
        return runtime.isBlocked(ipKey);
    }

    @Override
    public boolean blockIp(String ipKey, long expiresAtMillis, String reason) {
        return runtime.blockIp(ipKey, expiresAtMillis, reason);
    }

    @Override
    public boolean unblockIp(String ipKey) {
        return runtime.unblockIp(ipKey);
    }

    @Override
    public AntiBotStatus antiBotStatus() {
        return runtime.antiBotStatus();
    }

    @Override
    public BuilderStatus builderStatus() {
        return runtime.builderStatus();
    }

    @Override
    public BedrockStatus bedrockStatus() {
        return runtime.bedrockStatus();
    }

    @Override
    public List<dev.aegisps.antibot.EscalatingBlockPolicy.StrikeEntry> strikeEntries() {
        return runtime.strikeEntries();
    }

    @Override
    public int trackedStrikeEntries() {
        return runtime.trackedStrikeEntries();
    }

    @Override
    public long strikeEvictions() {
        return runtime.strikeEvictions();
    }

    @Override
    public int clearStrikeHistory() {
        return runtime.clearStrikeHistory();
    }

    @Override
    public boolean clearStrikeHistory(String ipKey) {
        return runtime.clearStrikeHistory(ipKey);
    }

    @Override
    public int maxStrikeEntries() {
        return runtime.maxStrikeEntries();
    }

    @Override
    public ProxyStatus proxyStatus() {
        return runtime.proxyStatus();
    }

    @Override
    public void flushState() {
        runtime.flushState();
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
