package dev.aegisps.network;

import dev.aegisps.AegisPacketShieldPlugin;
import dev.aegisps.guard.GuardRuntime;
import dev.aegisps.util.Reflect;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.local.LocalServerChannel;
import io.netty.util.concurrent.Future;
import org.bukkit.Bukkit;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Installs the protection pipeline by wrapping the child handler of Netty's
 * per-listener ServerBootstrapAcceptor. Paper does not expose a public API for
 * pre-decode connection hooks, so this uses a small, failure-checked reflection
 * shim scoped to the server's TCP listener channels.
 *
 * <p>Installation and uninstallation run on the acceptor's own event loop,
 * which makes the replacement visible to all subsequent accepts without relying
 * on cross-thread access to a final field.</p>
 */
public final class NetworkInjector {
    private final GuardRuntime runtime;
    private final Logger logger;
    private final List<Injection> injections = new ArrayList<>();
    private final AtomicBoolean installed = new AtomicBoolean();
    private final Method channelInitializerInit;

    public NetworkInjector(AegisPacketShieldPlugin plugin, GuardRuntime runtime) {
        this.runtime = runtime;
        this.logger = plugin.getLogger();
        try {
            Method method = ChannelInitializer.class.getDeclaredMethod("initChannel", Channel.class);
            method.setAccessible(true);
            this.channelInitializerInit = method;
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("Netty ChannelInitializer.initChannel is missing", e);
        }
    }

    /**
     * @return true when at least one TCP listener is protected
     */
    public boolean install() {
        if (!installed.compareAndSet(false, true)) {
            return true;
        }
        try {
            Object craftServer = Bukkit.getServer();
            Object minecraftServer = Reflect.call(craftServer, "getServer");
            Object connectionListener = Reflect.call(minecraftServer, "getConnection");
            Object rawChannels = Reflect.getField(connectionListener, "channels");
            if (!(rawChannels instanceof List<?> serverChannels)) {
                throw new IllegalStateException("ServerConnectionListener.channels has an unexpected type");
            }
            for (Object element : List.copyOf(serverChannels)) {
                if (!(element instanceof io.netty.channel.ChannelFuture future)) {
                    continue;
                }
                Channel serverChannel = future.channel();
                if (serverChannel instanceof LocalServerChannel) {
                    continue;
                }
                if (!serverChannel.isOpen()) {
                    continue;
                }
                AtomicReference<Throwable> failure = new AtomicReference<>();
                serverChannel.eventLoop().submit(() -> {
                    try {
                        installOn(serverChannel);
                    } catch (Throwable t) {
                        failure.set(t);
                    }
                }).syncUninterruptibly();
                if (failure.get() != null) {
                    if (failure.get() instanceof Exception exception) {
                        throw exception;
                    }
                    throw new IllegalStateException(failure.get());
                }
            }
            if (injections.isEmpty()) {
                throw new IllegalStateException("No TCP server listeners were found");
            }
            logger.info("AegisPacketShield: Netty hook installed on " + injections.size() + " listener(s).");
            return true;
        } catch (Throwable failure) {
            logger.log(Level.SEVERE, "AegisPacketShield: failed to inject the Netty hook. "
                    + "The plugin will be disabled so the server is not left unprotected. Cause: "
                    + failure.getMessage(), failure);
            uninstall();
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private void installOn(Channel serverChannel) throws Exception {
        ChannelPipeline pipeline = serverChannel.pipeline();
        ChannelHandler acceptor = findAcceptor(pipeline);
        if (acceptor == null) {
            throw new IllegalStateException("ServerBootstrapAcceptor is missing from the listener pipeline");
        }
        Field childHandlerField = Reflect.field(acceptor.getClass(), "childHandler");
        Object current = childHandlerField.get(acceptor);
        if (!(current instanceof ChannelInitializer<?> initializer)) {
            throw new IllegalStateException("childHandler is not a ChannelInitializer: "
                    + (current == null ? "null" : current.getClass().getName()));
        }
        if (initializer instanceof GuardChannelInitializer) {
            return;
        }
        ChannelInitializer<Channel> vanilla = (ChannelInitializer<Channel>) initializer;
        GuardChannelInitializer wrapper = new GuardChannelInitializer(
                vanilla, channelInitializerInit, runtime, logger);
        childHandlerField.set(acceptor, wrapper);
        if (childHandlerField.get(acceptor) != wrapper) {
            throw new IllegalStateException("Netty rejected the childHandler replacement");
        }
        injections.add(new Injection(serverChannel, acceptor, vanilla, wrapper));
    }

    private static ChannelHandler findAcceptor(ChannelPipeline pipeline) {
        ChannelHandler named = pipeline.get("init");
        if (named != null && named.getClass().getName().contains("ServerBootstrapAcceptor")) {
            return named;
        }
        for (Map.Entry<String, ChannelHandler> entry : pipeline) {
            if (entry.getValue().getClass().getName().contains("ServerBootstrapAcceptor")) {
                return entry.getValue();
            }
        }
        return null;
    }

    /** Restores every original child handler. Idempotent. */
    public void uninstall() {
        installed.set(false);
        List<Injection> snapshot = new ArrayList<>(injections);
        injections.clear();
        // The server channel can be obtained through the acceptor context only
        // while it is registered; store it explicitly in Injection for shutdown.
        for (Injection injection : snapshot) {
            Channel serverChannel = injection.serverChannel();
            if (serverChannel == null) {
                continue;
            }
            Future<?> restore = serverChannel.eventLoop().submit(() -> {
                try {
                    Field field = Reflect.field(injection.acceptor().getClass(), "childHandler");
                    if (field.get(injection.acceptor()) == injection.wrapper()) {
                        field.set(injection.acceptor(), injection.original());
                    }
                } catch (Throwable t) {
                    logger.log(Level.WARNING, "AegisPacketShield: failed to restore childHandler", t);
                }
            });
            try {
                restore.awaitUninterruptibly(2L, TimeUnit.SECONDS);
            } catch (RuntimeException ignored) {
                // shutting down
            }
        }
    }

    private record Injection(Channel serverChannel, Object acceptor, ChannelHandler original, ChannelHandler wrapper) {
    }
}
