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
        double budgetScale = adaptiveScale * session.bedrockMultiplier(settings);
        budgets.applyAdaptiveScale(settings, budgetScale);
        Settings.RateViolationConfig rateConfig = settings.packetGuard().rateViolation();
        Settings.RateFamilyPolicy totalPolicy = rateConfig.familyPolicies().get("total");
        if ((totalPolicy == null || totalPolicy.enabled()) && !budgets.packets.tryAcquire()) {
            metrics.packetRateViolations.increment();
            String detail = "total packet limit exceeded ("
                    + trim(settings.packetGuard().total().rate() * budgetScale) + "/s)";
            if (shouldKickOnRateViolation(session, rateConfig, "total", totalPolicy)) {
                fail(msg, "packet-rate-total", detail,
                        totalPolicy == null ? "" : totalPolicy.punishCommand());
            } else {
                ReferenceCountUtil.release(msg);
            }
            return;
        }

        Settings.BuilderModeConfig builder = settings.packetGuard().builderMode();
        boolean placement = builder.enabled()
                && "ServerboundUseItemOnPacket".equals(PacketInspector.baseName(packetName));
        boolean builderActive = false;
        if (placement) {
            long builderNow = System.nanoTime();
            if (session.recordBuilderPlacement(settings, builderNow)) {
                runtime.alerts().alert("builder", "alert-builder",
                        "player", session.playerName(),
                        "ip", session.ipKey(),
                        "seconds", Integer.toString(builder.idleSeconds()));
            }
            builderActive = session.builderActive(settings, builderNow);
        }

        String limitKey = PacketInspector.rateLimitKey(packetName);
        if (limitKey != null) {
            boolean builderLimit = placement && builderActive && "use-item".equals(limitKey);
            String policyFamily = builderLimit ? "use-item" : limitKey;
            Settings.RateFamilyPolicy policy = rateConfig.familyPolicies().get(policyFamily);
            TokenBucket bucket = builderLimit
                    ? budgets.builderPlaces
                    : budgets.limits.get(limitKey);
            if ((policy == null || policy.enabled())
                    && bucket != null && !bucket.tryAcquire()) {
                metrics.packetRateViolations.increment();
                Settings.BucketSpec spec = settings.packetGuard().rateLimits().get(limitKey);
                double effectiveScale = builderLimit
                        ? budgetScale * builder.rateMultiplier()
                        : budgetScale;
                String effectiveKey = builderLimit ? "builder-place" : limitKey;
                String detail = effectiveKey + " limit exceeded ("
                        + trim(spec.rate() * effectiveScale) + "/s, burst "
                        + trim(Math.max(1.0, spec.burst() * effectiveScale)) + ")";
                if (shouldKickOnRateViolation(session, rateConfig, policyFamily, policy)) {
                    fail(msg, "packet-rate:" + effectiveKey, detail,
                            policy == null ? "" : policy.punishCommand());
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
            if (violation.check().startsWith("item-")) {
                metrics.itemViolations.increment();
            }
            fail(msg, violation.check(), violation.detail());
            return;
        }
        ctx.fireChannelRead(msg);
    }

    private void fail(Object msg, String check, String detail) {
        fail(msg, check, detail, "");
    }

    private void fail(Object msg, String check, String detail, String punishCommand) {
        ReferenceCountUtil.release(msg);
        if (session.beginClosing()) {
            runtime.handleViolation(session, check, detail, true);
            runtime.runPunishCommand(session, check, punishCommand);
        }
    }

    private boolean shouldKickOnRateViolation(
            ConnectionSession target,
            Settings.RateViolationConfig config,
            String family,
            Settings.RateFamilyPolicy policy
    ) {
        if (policy == null) {
            return true;
        }
        return target.recordRateViolation(
                family, policy, config.enabled(), System.nanoTime()).kick();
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
