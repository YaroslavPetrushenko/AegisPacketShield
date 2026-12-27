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

    public static boolean isPaper1211() {
        return "Paper".equalsIgnoreCase(Bukkit.getName()) && "1.21.1".equals(serverVersion());
    }

    public static boolean hasPacketEvents() {
        return Bukkit.getPluginManager().getPlugin("packetevents") != null
                || Bukkit.getPluginManager().getPlugin("PacketEvents") != null;
    }

    public static String serverName() {
        return Bukkit.getName();
    }
}
