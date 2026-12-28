package benchmark;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import com.sun.management.OperatingSystemMXBean;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Small, plugin-independent server probe used by the benchmark harness.
 * It measures tick durations via Paper's ServerTickEndEvent, process CPU time,
 * TPS and heap usage between explicit start/stop commands.
 */
public final class BenchmarkProbe extends JavaPlugin implements Listener, CommandExecutor {
    private final List<Double> tickDurations = new ArrayList<>();
    private boolean collecting;
    private String label = "unnamed";
    private long wallStartNanos;
    private long collectionStartNanos;
    private long cpuStartNanos = -1L;
    private long heapStartBytes;

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        if (getCommand("benchprobe") != null) {
            getCommand("benchprobe").setExecutor(this);
        }
        getLogger().info("enable java=" + System.getProperty("java.version")
                + " paper=" + Bukkit.getBukkitVersion()
                + " plugins=" + String.join(",", java.util.Arrays.stream(getServer().getPluginManager().getPlugins())
                .map(plugin -> plugin.getName() + "@" + plugin.getDescription().getVersion()).toList()));
    }

    @EventHandler
    public void onTickEnd(ServerTickEndEvent event) {
        if (collecting) {
            double duration = event.getTickDuration();
            tickDurations.add(duration);
            if (duration > 50.0) {
                getLogger().warning(String.format(Locale.ROOT,
                        "slow_tick label=%s tick=%d offset_ms=%.3f duration_ms=%.3f",
                        label, event.getTickNumber(),
                        (System.nanoTime() - collectionStartNanos) / 1_000_000.0, duration));
            }
        }
    }

    private static long usedHeapBytes() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private static OperatingSystemMXBean osBean() {
        try {
            java.lang.management.OperatingSystemMXBean bean = ManagementFactory.getOperatingSystemMXBean();
            if (bean instanceof OperatingSystemMXBean extended) {
                return extended;
            }
        } catch (Throwable ignored) {
            // fall through
        }
        return null;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String commandLabel, String[] args) {
        String sub = args.length == 0 ? "snapshot" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("start")) {
            synchronized (this) {
                tickDurations.clear();
                label = args.length >= 2 ? args[1] : "unnamed";
                wallStartNanos = System.nanoTime();
                collectionStartNanos = wallStartNanos;
                heapStartBytes = usedHeapBytes();
                OperatingSystemMXBean os = osBean();
                cpuStartNanos = os == null ? -1L : os.getProcessCpuTime();
                collecting = true;
            }
            getLogger().info("started label=" + label);
        } else if (sub.equals("stop")) {
            String result;
            synchronized (this) {
                collecting = false;
                String stopLabel = args.length >= 2 ? args[1] : label;
                long elapsedNanos = Math.max(1L, System.nanoTime() - wallStartNanos);
                double elapsedMs = elapsedNanos / 1_000_000.0;
                long heapEndBytes = usedHeapBytes();
                OperatingSystemMXBean os = osBean();
                long cpuEndNanos = os == null ? -1L : os.getProcessCpuTime();
                long cpuUsedNanos = cpuStartNanos > 0L && cpuEndNanos >= cpuStartNanos ? cpuEndNanos - cpuStartNanos : -1L;
                double cpuUsedMs = cpuUsedNanos < 0L ? -1.0 : cpuUsedNanos / 1_000_000.0;
                double cpuPercent = cpuUsedNanos < 0L ? -1.0 : cpuUsedNanos * 100.0 / elapsedNanos;
                double processLoad = -1.0;
                try {
                    if (os != null) {
                        processLoad = os.getProcessCpuLoad() * 100.0;
                    }
                } catch (Throwable ignored) {
                    // leave unavailable
                }
                double[] tps = Bukkit.getServer().getTPS();
                double tps1 = tps.length > 0 ? tps[0] : -1.0;
                double tps5 = tps.length > 1 ? tps[1] : -1.0;
                double tps15 = tps.length > 2 ? tps[2] : -1.0;
                double averageTick = Bukkit.getServer().getAverageTickTime();
                List<Double> samples = new ArrayList<>(tickDurations);
                Collections.sort(samples);
                double tickAvg = mean(samples);
                double tickP50 = percentile(samples, 0.50);
                double tickP95 = percentile(samples, 0.95);
                double tickP99 = percentile(samples, 0.99);
                double tickMax = samples.isEmpty() ? 0.0 : samples.get(samples.size() - 1);
                int overruns = 0;
                for (double sample : samples) {
                    if (sample > 50.0) {
                        overruns++;
                    }
                }
                long heapMax = Runtime.getRuntime().maxMemory();
                result = String.format(Locale.ROOT,
                        "result label=%s elapsed_ms=%.3f tick_count=%d tick_avg_ms=%.4f tick_p50_ms=%.4f"
                                + " tick_p95_ms=%.4f tick_p99_ms=%.4f tick_max_ms=%.4f tick_overruns=%d"
                                + " tps1=%.4f tps5=%.4f tps15=%.4f avg_tick_ms=%.4f"
                                + " heap_used_start_mb=%.3f heap_used_end_mb=%.3f heap_used_delta_mb=%.3f heap_max_mb=%.3f"
                                + " online=%d cpu_used_ms=%.3f cpu_percent_one_core=%.3f process_cpu_load_pct=%.3f",
                        sanitize(stopLabel), elapsedMs, samples.size(), tickAvg, tickP50, tickP95, tickP99, tickMax,
                        overruns, tps1, tps5, tps15, averageTick,
                        heapStartBytes / 1_048_576.0, heapEndBytes / 1_048_576.0,
                        (heapEndBytes - heapStartBytes) / 1_048_576.0, heapMax / 1_048_576.0,
                        Bukkit.getOnlinePlayers().size(), cpuUsedMs, cpuPercent, processLoad);
            }
            getLogger().info(result);
        } else {
            double[] tps = Bukkit.getServer().getTPS();
            getLogger().info(String.format(Locale.ROOT,
                    "snapshot collectors=%s online=%d tps1=%.4f tps5=%.4f tps15=%.4f heap_used_mb=%.3f",
                    collecting, Bukkit.getOnlinePlayers().size(), tps.length > 0 ? tps[0] : -1.0,
                    tps.length > 1 ? tps[1] : -1.0, tps.length > 2 ? tps[2] : -1.0,
                    usedHeapBytes() / 1_048_576.0));
        }
        return true;
    }

    private static String sanitize(String value) {
        return value == null ? "unnamed" : value.replaceAll("[^A-Za-z0-9_.-]", "_");
    }

    private static double mean(List<Double> values) {
        if (values.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (double value : values) {
            sum += value;
        }
        return sum / values.size();
    }

    private static double percentile(List<Double> sorted, double quantile) {
        if (sorted.isEmpty()) {
            return 0.0;
        }
        int index = (int) Math.ceil(quantile * sorted.size()) - 1;
        index = Math.max(0, Math.min(sorted.size() - 1, index));
        return sorted.get(index);
    }
}
