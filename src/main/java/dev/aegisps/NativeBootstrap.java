package dev.aegisps;

import dev.aegisps.command.AegisCommand;
import dev.aegisps.api.AntiBotStatus;
import dev.aegisps.api.BlocklistStatus;
import dev.aegisps.api.BedrockStatus;
import dev.aegisps.api.BuilderStatus;
import dev.aegisps.api.ProxyStatus;
import dev.aegisps.api.ViolationRecord;
import dev.aegisps.config.MessageService;
import dev.aegisps.config.Settings;
import dev.aegisps.guard.GuardRuntime;
import dev.aegisps.guard.GuardMetrics;
import dev.aegisps.guard.IpBlockStore;
import dev.aegisps.listener.PlayerConnectionListener;
import dev.aegisps.log.PacketDebugLogger;
import dev.aegisps.network.NetworkInjector;
import dev.aegisps.util.ServerScheduling;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;

import java.io.File;
import java.util.List;
import java.util.Locale;

/**
 * Native Netty runtime for Paper/Folia. Keeping this bootstrap separate means
 * no native/Adventure classes are loaded on Spigot or Bukkit-based cores.
 */
public final class NativeBootstrap implements RuntimeHandle {
    private final AegisPacketShieldPlugin plugin;
    private final GuardRuntime runtime;
    private final NetworkInjector injector;
    private final ServerScheduling.TaskHandle maintenanceTask;

    private NativeBootstrap(
            AegisPacketShieldPlugin plugin,
            GuardRuntime runtime,
            NetworkInjector injector,
            ServerScheduling.TaskHandle maintenanceTask
    ) {
        this.plugin = plugin;
        this.runtime = runtime;
        this.injector = injector;
        this.maintenanceTask = maintenanceTask;
    }

    public static boolean isSupportedPlatform() {
        return PlatformSupport.supportsNativeRuntime();
    }

    public static String serverVersion() {
        String bukkitVersion = Bukkit.getBukkitVersion();
        int dash = bukkitVersion.indexOf('-');
        return dash > 0 ? bukkitVersion.substring(0, dash) : bukkitVersion;
    }

    public static RuntimeHandle start(
            AegisPacketShieldPlugin plugin,
            Settings settings,
            PacketDebugLogger debugLogger
    ) throws Exception {
        MessageService messages = MessageService.load(new File(plugin.getDataFolder(), "messages.yml"));
        GuardRuntime runtime = new GuardRuntime(plugin, settings, messages, debugLogger);
        NetworkInjector injector = new NetworkInjector(plugin, runtime);
        boolean hookAttempted = false;
        try {
            hookAttempted = true;
            if (!injector.install()) {
                throw new IllegalStateException("Native Netty hook could not be installed");
            }
            plugin.getServer().getPluginManager().registerEvents(new PlayerConnectionListener(runtime), plugin);
            PluginCommand command = plugin.getCommand("aegisps");
            if (command == null) {
                throw new IllegalStateException("Command 'aegisps' is not declared in plugin.yml");
            }
            AegisCommand executor = new AegisCommand(plugin, runtime);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
            ServerScheduling.TaskHandle task = ServerScheduling.runAsyncTimer(
                    plugin, runtime::maintenance, 600L, 600L);
            plugin.getLogger().info("AegisPacketShield " + plugin.getDescription().getVersion()
                    + " initialized the native Netty runtime on "
                    + PlatformSupport.serverName() + " " + PlatformSupport.serverVersion() + ". "
                    + "connection-guard=" + (settings.connectionGuard().enabled()
                    && !settings.connectionGuard().behindProxy())
                    + ", frame-guard=" + settings.frameGuard().enabled()
                    + ", packet-guard=" + settings.packetGuard().enabled());
            return new NativeBootstrap(plugin, runtime, injector, task);
        } catch (Throwable failure) {
            try {
                runtime.deactivate();
            } catch (Throwable ignored) {
                // startup failure cleanup
            }
            if (hookAttempted) {
                try {
                    injector.uninstall();
                } catch (Throwable ignored) {
                    // startup failure cleanup
                }
            }
            try {
                runtime.shutdown();
            } catch (Throwable ignored) {
                // startup failure cleanup
            }
            if (failure instanceof Exception exception) {
                throw exception;
            }
            throw new IllegalStateException(failure);
        }
    }

    @Override
    public String modeName() {
        return "native-netty";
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
        injector.uninstall();
    }

    @Override
    public void shutdown() {
        runtime.shutdown();
    }
}
