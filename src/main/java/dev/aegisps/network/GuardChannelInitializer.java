package dev.aegisps.network;

import dev.aegisps.guard.ConnectionSession;
import dev.aegisps.guard.FrameGuardHandler;
import dev.aegisps.guard.GuardRuntime;
import dev.aegisps.guard.ItemDecodeGuardHandler;
import dev.aegisps.guard.PacketGuardHandler;
import dev.aegisps.guard.PreDecompressGuardHandler;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelPipeline;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Wraps Paper's own child-channel initializer. Admission happens before the
 * vanilla initializer runs, so rejected connections never allocate a Minecraft
 * decoder, packet handler or player object. Accepted connections get the frame
 * guard after the splitter (and after Paper's decompressor once compression is
 * negotiated), before the packet decoder, and the packet guard directly before
 * the vanilla packet handler. Once compression is negotiated, a second guard is
 * installed before the decompressor to enforce the compressed and declared
 * decompressed frame limits before zlib runs.
 */
final class GuardChannelInitializer extends ChannelInitializer<Channel> {
    private final ChannelInitializer<Channel> delegate;
    private final Method delegateInit;
    private final GuardRuntime runtime;
    private final Logger logger;

    @SuppressWarnings("unchecked")
    GuardChannelInitializer(ChannelInitializer<?> delegate, Method delegateInit, GuardRuntime runtime, Logger logger) {
        this.delegate = (ChannelInitializer<Channel>) delegate;
        this.delegateInit = delegateInit;
        this.runtime = runtime;
        this.logger = logger;
    }

    @Override
    protected void initChannel(Channel channel) {
        if (!runtime.isActive()) {
            invokeDelegate(channel);
            return;
        }
        ConnectionSession session = runtime.openSession(channel);
        if (session == null) {
            // Rejected by connection guard: no vanilla handlers, no allocation.
            channel.close();
            return;
        }
        try {
            invokeDelegate(channel);
            ChannelPipeline pipeline = channel.pipeline();
            if (pipeline.get("splitter") == null || pipeline.get("packet_handler") == null) {
                throw new IllegalStateException("Expected Paper/Folia pipeline handlers are missing "
                        + "(splitter/packet_handler)");
            }
            if (pipeline.get("decoder") == null) {
                throw new IllegalStateException("Expected Paper/Folia pipeline handler is missing (decoder)");
            }
            pipeline.addAfter("splitter", GuardRuntime.FRAME_HANDLER, new FrameGuardHandler(session, runtime));
            pipeline.addBefore("decoder", GuardRuntime.ITEM_DECODE_GUARD,
                    new ItemDecodeGuardHandler(session, runtime));
            pipeline.addBefore("packet_handler", GuardRuntime.PACKET_HANDLER, new PacketGuardHandler(session, runtime));
            if (pipeline.get("decompress") != null
                    && pipeline.get(GuardRuntime.PRE_DECOMPRESS_HANDLER) == null) {
                pipeline.addBefore("decompress", GuardRuntime.PRE_DECOMPRESS_HANDLER,
                        new PreDecompressGuardHandler(session, runtime));
            }
            if (!runtime.isActive()) {
                if (pipeline.get(GuardRuntime.PRE_DECOMPRESS_HANDLER) != null) {
                    pipeline.remove(GuardRuntime.PRE_DECOMPRESS_HANDLER);
                }
                pipeline.remove(GuardRuntime.FRAME_HANDLER);
                if (pipeline.get(GuardRuntime.ITEM_DECODE_GUARD) != null) {
                    pipeline.remove(GuardRuntime.ITEM_DECODE_GUARD);
                }
                pipeline.remove(GuardRuntime.PACKET_HANDLER);
                session.closeNow();
            }
        } catch (Throwable failure) {
            logger.log(Level.SEVERE, "AegisPacketShield: failed to install the protection pipeline; connection closed", failure);
            session.closeNow();
        }
    }

    private void invokeDelegate(Channel channel) {
        try {
            delegateInit.invoke(delegate, channel);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Vanilla channel initializer failed", cause);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot call vanilla channel initializer", e);
        }
    }
}
