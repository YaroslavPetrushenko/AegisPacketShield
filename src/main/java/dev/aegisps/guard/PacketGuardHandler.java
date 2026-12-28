package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.ReferenceCountUtil;

/**
 * Inbound handler placed directly before the vanilla packet handler. It checks
 * decoded serverbound packets without cancelling or rewriting legitimate ones.
 */
public final class PacketGuardHandler extends ChannelInboundHandlerAdapter {
    private final ConnectionSession session;
    private final GuardRuntime runtime;

    public PacketGuardHandler(ConnectionSession session, GuardRuntime runtime) {
        this.session = session;
        this.runtime = runtime;
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        if (!runtime.isActive()) {
            ctx.fireChannelRead(msg);
            return;
        }
        // Class#getSimpleName() drops the outer class for nested packet implementations
        // (for example "StatusOnly" instead of "ServerboundMovePlayerPacket$StatusOnly").
        // Derive the name from the binary name so every serverbound packet is inspected.
        String packetName = packetClassName(msg.getClass());
        if (!packetName.startsWith("Serverbound")) {
            ctx.fireChannelRead(msg);
            return;
        }
        Settings settings = runtime.settings();

        if (settings.packetGuard().enabled() && session.isDebugging() && session.takeDebugSlot()) {
            runtime.debugLogger().log(session.playerName(), session.ipKey(), packetName,
                    PacketInspector.describe(packetName, msg));
        }

        if (!settings.packetGuard().enabled() || session.bypassed()) {
            if (!session.isClosing()) {
                ctx.fireChannelRead(msg);
            } else {
                ReferenceCountUtil.release(msg);
            }
            return;
        }
        if (session.isClosing()) {
            ReferenceCountUtil.release(msg);
            return;
        }

        GuardMetrics metrics = runtime.metrics();
        metrics.packetsTotal.increment();
        ConnectionSession.Budgets budgets = session.budgets(settings, runtime.guard().generation());
        double adaptiveScale = runtime.guard().adaptiveScale();
        budgets.applyAdaptiveScale(settings, adaptiveScale);
        if (!budgets.packets.tryAcquire()) {
            metrics.packetRateViolations.increment();
            String detail = "total packet limit exceeded ("
                    + trim(settings.packetGuard().total().rate() * adaptiveScale) + "/s)";
            if (shouldKickOnRateViolation(settings)) {
                fail(msg, "packet-rate-total", detail);
            } else {
                ReferenceCountUtil.release(msg);
            }
            return;
        }

        String limitKey = PacketInspector.rateLimitKey(packetName);
        if (limitKey != null) {
            TokenBucket bucket = budgets.limits.get(limitKey);
            if (bucket != null && !bucket.tryAcquire()) {
                metrics.packetRateViolations.increment();
                Settings.BucketSpec spec = settings.packetGuard().rateLimits().get(limitKey);
                String detail = limitKey + " limit exceeded ("
                        + trim(spec.rate() * adaptiveScale) + "/s, burst "
                        + trim(Math.max(1.0, spec.burst() * adaptiveScale)) + ")";
                if (shouldKickOnRateViolation(settings)) {
                    fail(msg, "packet-rate:" + limitKey, detail);
                } else {
                    ReferenceCountUtil.release(msg);
                }
                return;
            }
        }

        PacketInspector.Violation violation;
        try {
            violation = PacketInspector.validate(packetName, msg, settings);
        } catch (RuntimeException e) {
            // A server update that changes packet accessors must not break normal play.
            runtime.reportInspectionFailure(packetName, e);
            violation = null;
        }
        if (violation != null) {
            metrics.payloadViolations.increment();
            fail(msg, violation.check(), violation.detail());
            return;
        }
        ctx.fireChannelRead(msg);
    }

    private void fail(Object msg, String check, String detail) {
        ReferenceCountUtil.release(msg);
        if (session.beginClosing()) {
            runtime.handleViolation(session, check, detail, true);
        }
    }

    private boolean shouldKickOnRateViolation(Settings settings) {
        Settings.RateViolationConfig config = settings.packetGuard().rateViolation();
        if (!config.enabled()) {
            return true;
        }
        return session.recordRateViolation(config, System.nanoTime()) >= config.kickAt();
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
    }

    private static String packetClassName(Class<?> type) {
        String binaryName = type.getName();
        int lastDot = binaryName.lastIndexOf('.');
        return lastDot >= 0 ? binaryName.substring(lastDot + 1) : binaryName;
    }
}
