package dev.aegisps.compat;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;

/**
 * Watches Paper/Folia's compression negotiation event. PacketEvents uses the
 * same event to relocate its decoder; our watcher then installs the pre-zlib
 * guard before the vanilla decompressor.
 */
final class CompatCompressionWatcher extends ChannelInboundHandlerAdapter {
    private final CompatRuntime runtime;

    CompatCompressionWatcher(CompatRuntime runtime) {
        this.runtime = runtime;
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object event) throws Exception {
        if (event != null
                && "io.papermc.paper.network.ConnectionEvent".equals(event.getClass().getName())) {
            runtime.onCompressionEvent(ctx.channel(), event.toString());
        }
        super.userEventTriggered(ctx, event);
    }
}
