package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.util.ReferenceCountUtil;

/**
 * Inbound handler placed after decompression and before the packet decoder.
 * It enforces decompressed frame size and rate limits before packet-id decoding
 * and NBT parsing. When Paper enables compression, this handler also installs
 * {@link PreDecompressGuardHandler} before the decompressor.
 */
public final class FrameGuardHandler extends ChannelInboundHandlerAdapter {
    private final ConnectionSession session;
    private final GuardRuntime runtime;

    public FrameGuardHandler(ConnectionSession session, GuardRuntime runtime) {
        this.session = session;
        this.runtime = runtime;
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
        if (evt != null && "io.papermc.paper.network.ConnectionEvent".equals(evt.getClass().getName())) {
            String event = evt.toString();
            ChannelPipeline pipeline = ctx.pipeline();
            if ("COMPRESSION_THRESHOLD_SET".equals(event)) {
                if (pipeline.get("decompress") != null
                        && pipeline.get(GuardRuntime.PRE_DECOMPRESS_HANDLER) == null) {
                    pipeline.addBefore("decompress", GuardRuntime.PRE_DECOMPRESS_HANDLER,
                            new PreDecompressGuardHandler(session, runtime));
                }
            } else if ("COMPRESSION_DISABLED".equals(event)
                    && pipeline.get(GuardRuntime.PRE_DECOMPRESS_HANDLER) != null) {
                pipeline.remove(GuardRuntime.PRE_DECOMPRESS_HANDLER);
            }
            repositionItemGuard(pipeline);
        }
        super.userEventTriggered(ctx, evt);
    }

    /**
     * Paper inserts the decompressor immediately before the decoder after
     * compression is negotiated. Keep the item guard after decompression and
     * immediately before the decoder so it never inspects compressed bytes.
     */
    private void repositionItemGuard(ChannelPipeline pipeline) {
        ChannelHandler guard = pipeline.get(GuardRuntime.ITEM_DECODE_GUARD);
        ChannelHandler decoder = pipeline.get("decoder");
        if (guard == null || decoder == null) {
            return;
        }
        java.util.List<String> names = pipeline.names();
        int guardIndex = names.indexOf(GuardRuntime.ITEM_DECODE_GUARD);
        int decoderIndex = names.indexOf("decoder");
        if (guardIndex >= 0 && decoderIndex == guardIndex + 1) {
            return;
        }
        pipeline.remove(guard);
        // Netty forbids re-adding a non-@Sharable handler instance. Install a
        // fresh per-channel guard after the decompressor instead of moving the
        // original handler object.
        pipeline.addBefore("decoder", GuardRuntime.ITEM_DECODE_GUARD,
                new ItemDecodeGuardHandler(session, runtime));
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

        double adaptiveScale = runtime.guard().adaptiveScale();
        double budgetScale = adaptiveScale * session.bedrockMultiplier(settings);
        Settings.RateViolationConfig rateConfig = settings.packetGuard().rateViolation();
        ConnectionSession.FrameVerdict verdict = session.tryFrame(
                bytes, settings, runtime.guard().generation(), budgetScale);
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
                String detail = "frame rate exceeded ("
                        + trim(settings.frameGuard().framesPerSecond() * budgetScale) + "/s)";
                Settings.RateFamilyPolicy policy = rateConfig.familyPolicies().get("frame-rate");
                if (shouldKickOnRateViolation(rateConfig, "frame-rate", policy)) {
                    fail("frame-rate", detail, policy == null ? "" : policy.punishCommand());
                }
            }
            case BYTE_RATE -> {
                ReferenceCountUtil.release(msg);
                metrics.frameViolations.increment();
                String detail = "receive speed exceeded ("
                        + trim(settings.frameGuard().bytesPerSecond() * budgetScale) + " B/s)";
                Settings.RateFamilyPolicy policy = rateConfig.familyPolicies().get("frame-bytes");
                if (shouldKickOnRateViolation(rateConfig, "frame-bytes", policy)) {
                    fail("frame-bytes", detail, policy == null ? "" : policy.punishCommand());
                }
            }
            case GLOBAL_RATE -> {
                // Drop only this frame; per-session budgets still punish a flooder.
                ReferenceCountUtil.release(msg);
                runtime.guard().recordGlobalFrameDrop();
            }
        }
    }

    private void fail(String check, String detail) {
        fail(check, detail, "");
    }

    private void fail(String check, String detail, String punishCommand) {
        if (session.beginClosing()) {
            runtime.handleViolation(session, check, detail, false);
            runtime.runPunishCommand(session, check, punishCommand);
        }
    }

    private boolean shouldKickOnRateViolation(
            Settings.RateViolationConfig config,
            String family,
            Settings.RateFamilyPolicy policy
    ) {
        if (policy == null) {
            return true;
        }
        return session.recordRateViolation(
                family, policy, config.enabled(), System.nanoTime()).kick();
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
    }
}
