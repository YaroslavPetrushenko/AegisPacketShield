package dev.aegisps.compat;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;

/** Binds the Bukkit player to its PacketEvents channel session on join. */
public final class CompatListener implements Listener {
    private final CompatRuntime runtime;

    public CompatListener(CompatRuntime runtime) {
        this.runtime = runtime;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerLogin(PlayerLoginEvent event) {
        runtime.handleProxyLogin(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        runtime.bindPlayer(event.getPlayer());
    }
}
