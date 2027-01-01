package dev.aegisps.g1probe;

import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.EventLoop;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.locks.LockSupport;

/**
 * Test-only latency probe for the G1 decoder corpus. A daemon sampler thread
 * posts a lightweight task to Paper's first open TCP listener event loop every
 * few milliseconds and records the round-trip delay. This directly observes
 * how long that event loop is blocked by packet decoding or guard work without
 * depending on an OS timer wake-up inside the event loop itself.
 *
 * <p>Not part of the AegisPacketShield jar and never loaded by production
 * servers. Build and usage are documented in benchmarks/g1/README.md.</p>
 */
public final class G1LatencyProbe extends JavaPlugin implements CommandExecutor {
    private static final long PERIOD_NANOS = 2_000_000L;
    private final List<Long> samples = Collections.synchronizedList(new ArrayList<>());
    private volatile boolean active;
    private volatile Thread sampler;
    private EventLoop eventLoop;

    @Override
    public void onEnable() {
        if (getCommand("g1probe") != null) {
            getCommand("g1probe").setExecutor(this);
        }
        getLogger().info("G1LatencyProbe ready period-us=" + (PERIOD_NANOS / 1_000L));
    }

    @Override
    public void onDisable() {
        stopMeasurement(false);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("Usage: /g1probe <start|stop> [label]");
            return true;
        }
        if ("start".equalsIgnoreCase(args[0])) {
            String measurementLabel = args.length > 1 ? args[1] : "default";
            startMeasurement(measurementLabel);
            sender.sendMessage("G1LatencyProbe started " + measurementLabel);
            return true;
        }
        if ("stop".equalsIgnoreCase(args[0])) {
            stopMeasurement(true);
            sender.sendMessage("G1LatencyProbe stopped");
            return true;
        }
        sender.sendMessage("Usage: /g1probe <start|stop> [label]");
        return true;
    }

    private void startMeasurement(String label) {
        stopMeasurement(false);
        try {
            eventLoop = findEventLoop();
        } catch (ReflectiveOperationException failure) {
            getLogger().warning("G1PROBE_ERROR " + failure);
            return;
        }
        if (eventLoop == null) {
            getLogger().warning("G1PROBE_ERROR no open TCP listener event loop found");
            return;
        }
        samples.clear();
        active = true;
        EventLoop loop = eventLoop;
        Thread thread = new Thread(() -> {
            long next = System.nanoTime();
            while (active) {
                long sent = System.nanoTime();
                loop.execute(() -> {
                    if (active) {
                        samples.add(Math.max(0L, System.nanoTime() - sent));
                    }
                });
                next += PERIOD_NANOS;
                long wait = next - System.nanoTime();
                if (wait <= 0L) {
                    next = System.nanoTime();
                    continue;
                }
                LockSupport.parkNanos(wait);
                if (Thread.interrupted()) {
                    return;
                }
            }
        }, "g1-event-loop-sampler");
        thread.setDaemon(true);
        sampler = thread;
        thread.start();
        getLogger().info("G1PROBE_START label=" + label + " period_us=" + (PERIOD_NANOS / 1_000L));
    }

    private void stopMeasurement(boolean emitResult) {
        boolean wasActive = active;
        active = false;
        Thread thread = sampler;
        sampler = null;
        if (thread != null) {
            thread.interrupt();
            try {
                thread.join(1000L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        if (!emitResult || !wasActive) {
            return;
        }
        List<Long> copy;
        synchronized (samples) {
            copy = new ArrayList<>(samples);
        }
        Collections.sort(copy);
        int count = copy.size();
        long over50ms = copy.stream().filter(value -> value > 50_000_000L).count();
        long over100ms = copy.stream().filter(value -> value > 100_000_000L).count();
        String json = String.format(Locale.ROOT,
                "{\"samples\":%d,\"p50_us\":%.1f,\"p95_us\":%.1f,\"p99_us\":%.1f,"
                        + "\"max_us\":%.1f,\"mean_us\":%.1f,\"over_50ms\":%d,\"over_100ms\":%d}",
                count,
                percentileUs(copy, 50.0),
                percentileUs(copy, 95.0),
                percentileUs(copy, 99.0),
                count == 0 ? 0.0 : copy.get(count - 1) / 1_000.0,
                meanUs(copy),
                over50ms,
                over100ms);
        getLogger().info("G1PROBE_RESULT " + json);
    }

    private static double percentileUs(List<Long> sorted, double percentile) {
        if (sorted.isEmpty()) {
            return 0.0;
        }
        int rank = (int) Math.ceil(percentile / 100.0 * sorted.size());
        int index = Math.max(0, Math.min(sorted.size() - 1, rank - 1));
        return sorted.get(index) / 1_000.0;
    }

    private static double meanUs(List<Long> values) {
        if (values.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (long value : values) {
            sum += value;
        }
        return sum / values.size() / 1_000.0;
    }

    private static EventLoop findEventLoop() throws ReflectiveOperationException {
        Object craftServer = Bukkit.getServer();
        Method getServer = craftServer.getClass().getMethod("getServer");
        Object minecraftServer = getServer.invoke(craftServer);
        Method getConnection = minecraftServer.getClass().getMethod("getConnection");
        Object connection = getConnection.invoke(minecraftServer);
        Field channels = connection.getClass().getDeclaredField("channels");
        channels.setAccessible(true);
        Object raw = channels.get(connection);
        if (!(raw instanceof List<?> list)) {
            return null;
        }
        for (Object element : List.copyOf(list)) {
            if (element instanceof ChannelFuture future) {
                Channel channel = future.channel();
                if (channel.isOpen()) {
                    return channel.eventLoop();
                }
            }
        }
        return null;
    }
}
