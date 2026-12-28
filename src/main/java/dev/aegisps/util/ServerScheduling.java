package dev.aegisps.util;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Scheduler facade for Paper and Folia. Folia's scheduler API lives in a
 * separate nested class so that Spigot and Bukkit servers never load it.
 */
public final class ServerScheduling {
    private static final boolean FOLIA = detectFolia();

    private ServerScheduling() {
    }

    @FunctionalInterface
    public interface TaskHandle {
        void cancel();
    }

    public static boolean isFolia() {
        return FOLIA;
    }

    public static TaskHandle runAsyncTimer(Plugin plugin, Runnable task, long delayTicks, long periodTicks) {
        if (FOLIA) {
            return FoliaBridge.runAsyncTimer(plugin, task, delayTicks, periodTicks);
        }
        BukkitTask scheduled = Bukkit.getScheduler()
                .runTaskTimerAsynchronously(plugin, task, delayTicks, periodTicks);
        return scheduled::cancel;
    }

    /**
     * Runs a task on the player's owning region thread on Folia, or on the main
     * thread on Paper/Spigot. Returns false when the task could not be scheduled.
     */
    public static boolean runForPlayer(Plugin plugin, Player player, Runnable task) {
        if (FOLIA) {
            return FoliaBridge.runForPlayer(plugin, player, task);
        }
        try {
            if (Bukkit.isPrimaryThread()) {
                if (!plugin.isEnabled()) {
                    return false;
                }
                task.run();
            } else {
                Bukkit.getScheduler().runTask(plugin, task);
            }
            return true;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /**
     * Runs a task on the main thread (Paper/Spigot) or the global region thread
     * (Folia). Returns false when the plugin is disabled already.
     */
    public static boolean runGlobal(Plugin plugin, Runnable task) {
        if (FOLIA) {
            return FoliaBridge.runGlobal(plugin, task);
        }
        try {
            Bukkit.getScheduler().runTask(plugin, task);
            return true;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    private static boolean detectFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer", false,
                    ServerScheduling.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError ignored) {
            return "Folia".equalsIgnoreCase(Bukkit.getName());
        }
    }

    /**
     * Only loaded on Folia. Keeping it separate avoids linking Paper/Folia
     * scheduler classes when running on Spigot.
     */
    private static final class FoliaBridge {
        private FoliaBridge() {
        }

        static TaskHandle runAsyncTimer(Plugin plugin, Runnable task, long delayTicks, long periodTicks) {
            AtomicReference<ScheduledTask> reference = new AtomicReference<>();
            long delayMillis = Math.max(0L, delayTicks) * 50L;
            long periodMillis = Math.max(1L, periodTicks) * 50L;
            ScheduledTask scheduled = Bukkit.getAsyncScheduler().runAtFixedRate(plugin, ignored -> {
                reference.set(ignored);
                task.run();
            }, delayMillis, periodMillis, TimeUnit.MILLISECONDS);
            reference.compareAndSet(null, scheduled);
            return () -> {
                ScheduledTask current = reference.getAndSet(null);
                if (current != null) {
                    current.cancel();
                }
            };
        }

        static boolean runForPlayer(Plugin plugin, Player player, Runnable task) {
            try {
                if (!player.isOnline()) {
                    return false;
                }
                ScheduledTask scheduled = player.getScheduler()
                        .run(plugin, ignored -> task.run(), null);
                return scheduled != null;
            } catch (RuntimeException failure) {
                return false;
            }
        }

        static boolean runGlobal(Plugin plugin, Runnable task) {
            try {
                Bukkit.getGlobalRegionScheduler().execute(plugin, task);
                return true;
            } catch (RuntimeException failure) {
                return false;
            }
        }
    }
}
