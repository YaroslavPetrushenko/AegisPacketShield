package dev.aegisps.compat;

import dev.aegisps.config.Settings;
import dev.aegisps.guard.CompressionFrameInspector;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.ReferenceCountUtil;

/**
 * Compatibility-runtime counterpart of the native pre-zlib guard. It validates
 * the compressed frame before PacketEvents or the vanilla decompressor can
 * inflate it. The session is resolved from the channel attribute because
 * PacketEvents admits it on the first handshake packet.
 */
final class CompatPreDecompressGuard extends ChannelInboundHandlerAdapter {
    private final Channel channel;
    private final CompatRuntime runtime;

    CompatPreDecompressGuard(Channel channel, CompatRuntime runtime) {
        this.channel = channel;
        this.runtime = runtime;
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        if (!(msg instanceof ByteBuf buffer) || !runtime.isActive()) {
            ctx.fireChannelRead(msg);
            return;
        }
        Settings.FrameGuardConfig frameGuard = runtime.settings().frameGuard();
        if (!frameGuard.enabled()) {
            ctx.fireChannelRead(msg);
            return;
        }
        CompatSession session = channel.attr(CompatSession.ATTRIBUTE).get();
        if (session == null) {
            ctx.fireChannelRead(msg);
            return;
        }
        if (session.isClosing()) {
            ReferenceCountUtil.release(msg);
            return;
        }

        CompressionFrameInspector.Header header = CompressionFrameInspector.header(buffer);
        CompressionFrameInspector.Verdict verdict = CompressionFrameInspector.evaluate(
                buffer, frameGuard.maxFrameBytes(), frameGuard.maxCompressedFrameBytes());
        switch (verdict) {
            case ACCEPT -> ctx.fireChannelRead(msg);
            case TOO_LARGE_DECOMPRESSED -> reject(msg, session,
                    "decompressed-frame-size",
                    "declared decompressed frame " + header.declaredLength() + " B > "
                            + frameGuard.maxFrameBytes() + " B");
            case TOO_LARGE_COMPRESSED -> reject(msg, session,
                    "compressed-frame-size",
                    "compressed payload " + CompressionFrameInspector.payloadBytes(buffer) + " B > "
                            + frameGuard.maxCompressedFrameBytes() + " B");
            case MALFORMED -> reject(msg, session,
                    "compression-header",
                    "malformed compression header or declared length");
        }
    }

    private void reject(Object msg, CompatSession session, String check, String detail) {
        ReferenceCountUtil.release(msg);
        runtime.handlePreDecompressViolation(session, check, detail);
    }
}
