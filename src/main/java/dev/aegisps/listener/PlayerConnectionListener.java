package dev.aegisps.listener;

import dev.aegisps.guard.GuardRuntime;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;

/** Associates the Bukkit player with the guard session on its Netty channel. */
public final class PlayerConnectionListener implements Listener {
    private final GuardRuntime runtime;

    public PlayerConnectionListener(GuardRuntime runtime) {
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
