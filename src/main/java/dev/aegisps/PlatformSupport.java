package dev.aegisps;

import org.bukkit.Bukkit;

/** Detection helpers that load no native or PacketEvents classes themselves. */
public final class PlatformSupport {
    private PlatformSupport() {
    }

    public static String serverVersion() {
        String bukkitVersion = Bukkit.getBukkitVersion();
        int dash = bukkitVersion.indexOf('-');
        return dash > 0 ? bukkitVersion.substring(0, dash) : bukkitVersion;
    }

    /**
     * Paper and Folia share the Mojang-mapped Netty pipeline used by the native
     * runtime. Other platforms keep using the PacketEvents compatibility runtime.
     */
    public static boolean supportsNativeRuntime() {
        String name = Bukkit.getName();
        if (!"Paper".equalsIgnoreCase(name) && !"Folia".equalsIgnoreCase(name)) {
            return false;
        }
        String version = serverVersion();
        return version.startsWith("1.21") || version.startsWith("26.");
    }

    public static boolean hasPacketEvents() {
        return Bukkit.getPluginManager().getPlugin("packetevents") != null
                || Bukkit.getPluginManager().getPlugin("PacketEvents") != null;
    }

    public static String serverName() {
        return Bukkit.getName();
    }
}
