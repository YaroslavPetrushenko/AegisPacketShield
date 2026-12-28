package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.ReferenceCountUtil;

/**
 * Runs before Minecraft's decompressor. It rejects frames whose declared
 * decompressed length or compressed payload exceeds policy, so zlib and the
 * output allocation are never reached for hostile frames.
 */
public final class PreDecompressGuardHandler extends ChannelInboundHandlerAdapter {
    private final ConnectionSession session;
    private final GuardRuntime runtime;

    public PreDecompressGuardHandler(ConnectionSession session, GuardRuntime runtime) {
        this.session = session;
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
        if (session.isClosing()) {
            ReferenceCountUtil.release(msg);
            return;
        }

        CompressionFrameInspector.Header header = CompressionFrameInspector.header(buffer);
        CompressionFrameInspector.Verdict verdict = CompressionFrameInspector.evaluate(
                buffer, frameGuard.maxFrameBytes(), frameGuard.maxCompressedFrameBytes());
        switch (verdict) {
            case ACCEPT -> ctx.fireChannelRead(msg);
            case TOO_LARGE_DECOMPRESSED -> reject(msg,
                    "decompressed-frame-size",
                    "declared decompressed frame " + header.declaredLength() + " B > "
                            + frameGuard.maxFrameBytes() + " B");
            case TOO_LARGE_COMPRESSED -> reject(msg,
                    "compressed-frame-size",
                    "compressed payload " + CompressionFrameInspector.payloadBytes(buffer) + " B > "
                            + frameGuard.maxCompressedFrameBytes() + " B");
            case MALFORMED -> reject(msg,
                    "compression-header",
                    "malformed compression header or declared length");
        }
    }

    private void reject(Object msg, String check, String detail) {
        ReferenceCountUtil.release(msg);
        GuardMetrics metrics = runtime.metrics();
        metrics.frameViolations.increment();
        if (!"compression-header".equals(check)) {
            metrics.oversizeFrames.increment();
        }
        if (session.beginClosing()) {
            runtime.handleViolation(session, check, detail, false);
        }
    }
}
