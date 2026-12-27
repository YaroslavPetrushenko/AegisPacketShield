package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.ReferenceCountUtil;

/**
 * Inbound handler placed between Paper's frame splitter/decompressor and the
 * packet decoder. When compression is negotiated, Paper inserts its
 * decompression handler directly after the splitter, so this guard enforces
 * frame size and rate limits on decompressed frames before packet-id decoding
 * and NBT parsing. The outer compressed frame size is bounded by Paper itself.
 */
public final class FrameGuardHandler extends ChannelInboundHandlerAdapter {
    private final ConnectionSession session;
    private final GuardRuntime runtime;

    public FrameGuardHandler(ConnectionSession session, GuardRuntime runtime) {
        this.session = session;
        this.runtime = runtime;
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        if (!(msg instanceof ByteBuf buffer) || !runtime.isActive()) {
            ctx.fireChannelRead(msg);
            return;
        }
        Settings settings = runtime.settings();
        if (!settings.frameGuard().enabled()) {
            ctx.fireChannelRead(msg);
            return;
        }
        if (session.isClosing()) {
            ReferenceCountUtil.release(msg);
            return;
        }

        int bytes = buffer.readableBytes();
        GuardMetrics metrics = runtime.metrics();
        metrics.framesTotal.increment();
        metrics.frameBytesTotal.add(Math.max(0, bytes));

        ConnectionSession.FrameVerdict verdict = session.tryFrame(bytes, settings, runtime.guard().generation());
        switch (verdict) {
            case ALLOW -> ctx.fireChannelRead(msg);
            case TOO_LARGE -> {
                ReferenceCountUtil.release(msg);
                metrics.frameViolations.increment();
                metrics.oversizeFrames.increment();
                fail("frame-size", "frame size " + bytes + " B > "
                        + settings.frameGuard().maxFrameBytes() + " B");
            }
            case FRAME_RATE -> {
                ReferenceCountUtil.release(msg);
                metrics.frameViolations.increment();
                fail("frame-rate", "frame rate exceeded ("
                        + trim(settings.frameGuard().framesPerSecond()) + "/s)");
            }
            case BYTE_RATE -> {
                ReferenceCountUtil.release(msg);
                metrics.frameViolations.increment();
                fail("frame-bytes", "receive speed exceeded ("
                        + trim(settings.frameGuard().bytesPerSecond()) + " B/s)");
            }
            case GLOBAL_RATE -> {
                // Drop only this frame; per-session budgets still punish a flooder.
                ReferenceCountUtil.release(msg);
                runtime.guard().recordGlobalFrameDrop();
            }
        }
    }

    private void fail(String check, String detail) {
        if (session.beginClosing()) {
            runtime.handleViolation(session, check, detail, false);
        }
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
    }
}
