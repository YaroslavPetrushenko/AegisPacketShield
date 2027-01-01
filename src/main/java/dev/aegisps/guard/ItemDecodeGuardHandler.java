package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import dev.aegisps.util.Reflect;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.util.ReferenceCountUtil;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Locale;

/**
 * Pre-decode item-packet guard placed after decompression and immediately
 * before Paper/Folia's packet decoder. It enforces the hard decode-elision
 * policy and the raw item-packet byte budget before the vanilla item codec
 * runs. Structural item/NBT budgets are checked after decode by
 * {@link PacketInspector}.
 *
 * <p>Packet ids are resolved from the live decoder's dispatch table, so the
 * guard does not hardcode version-specific packet numbers.</p>
 */
public final class ItemDecodeGuardHandler extends ChannelInboundHandlerAdapter {
    private final ConnectionSession session;
    private final GuardRuntime runtime;
    private Object cachedProtocolInfo;
    private Targets cachedTargets = Targets.NONE;

    public ItemDecodeGuardHandler(ConnectionSession session, GuardRuntime runtime) {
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
        if (!settings.packetGuard().enabled() || session.bypassed()) {
            ctx.fireChannelRead(msg);
            return;
        }
        if (session.isClosing()) {
            ReferenceCountUtil.release(msg);
            return;
        }
        Settings.ItemGuardConfig guard = settings.packetGuard().itemGuard();
        if (!guard.enabled()) {
            ctx.fireChannelRead(msg);
            return;
        }
        ItemKind kind;
        try {
            kind = identify(ctx.pipeline(), buffer);
        } catch (RuntimeException failure) {
            // A future server build with a different decoder layout must not
            // break normal play. Post-decode structural checks still apply.
            runtime.reportInspectionFailure("item-pre-decode", failure);
            ctx.fireChannelRead(msg);
            return;
        }
        if (kind == null) {
            ctx.fireChannelRead(msg);
            return;
        }
        Settings.ItemDecodePolicy policy = guard.decodingPolicy();
        if (policy == Settings.ItemDecodePolicy.ALL
                || (policy == Settings.ItemDecodePolicy.CREATIVE
                && kind == ItemKind.CREATIVE_SLOT)) {
            GuardMetrics metrics = runtime.metrics();
            metrics.itemViolations.increment();
            metrics.itemDecodeDenials.increment();
            fail(msg, "item-decode-policy",
                    "item decoding denied by " + policy.name().toLowerCase(Locale.ROOT)
                            + " policy for " + kind.label);
            return;
        }
        int bytes = buffer.readableBytes();
        if (bytes > guard.maxItemPacketBytes()) {
            runtime.metrics().itemViolations.increment();
            fail(msg, "item-packet-bytes",
                    kind.label + " packet " + bytes + " B > "
                            + guard.maxItemPacketBytes() + " B");
            return;
        }
        ctx.fireChannelRead(msg);
    }

    private ItemKind identify(ChannelPipeline pipeline, ByteBuf buffer) {
        Object decoder = findPacketDecoder(pipeline);
        if (decoder == null) {
            return null;
        }
        Object protocolInfo = Reflect.getField(decoder, "protocolInfo");
        if (protocolInfo != cachedProtocolInfo) {
            cachedTargets = resolveTargets(protocolInfo);
            cachedProtocolInfo = protocolInfo;
        }
        int packetId = peekVarInt(buffer);
        if (packetId < 0) {
            return null;
        }
        return cachedTargets.byId(packetId);
    }

    private static Object findPacketDecoder(ChannelPipeline pipeline) {
        ChannelHandler named = pipeline.get("decoder");
        if (named != null && named.getClass().getName().endsWith(".PacketDecoder")) {
            return named;
        }
        for (var entry : pipeline) {
            if (entry.getValue().getClass().getName().endsWith(".PacketDecoder")) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static Targets resolveTargets(Object protocolInfo) {
        Object codec = Reflect.call(protocolInfo, "codec");
        Object byId = listField(codec);
        if (!(byId instanceof List<?> entries)) {
            return Targets.NONE;
        }
        int clickId = -1;
        int creativeId = -1;
        for (int index = 0; index < entries.size(); index++) {
            Object entry = entries.get(index);
            Object type = entryField(entry, "type");
            String name = packetTypeName(type);
            if (name == null) {
                continue;
            }
            String normalized = name.toLowerCase(Locale.ROOT);
            int colon = normalized.indexOf(':');
            if (colon >= 0) {
                normalized = normalized.substring(colon + 1);
            }
            switch (normalized) {
                case "container_click", "window_click", "click_window" -> clickId = index;
                case "set_creative_mode_slot", "set_creative_slot", "creative_inventory_action" ->
                        creativeId = index;
                default -> {
                }
            }
        }
        if (clickId < 0 && creativeId < 0) {
            return Targets.NONE;
        }
        return new Targets(clickId, creativeId);
    }

    private static String packetTypeName(Object type) {
        if (type == null) {
            return null;
        }
        try {
            Object id = Reflect.call(type, "id");
            return id == null ? null : id.toString();
        } catch (IllegalStateException missing) {
            return type.toString();
        }
    }

    private static Object entryField(Object entry, String fieldName) {
        try {
            return Reflect.getField(entry, fieldName);
        } catch (IllegalStateException missing) {
            return null;
        }
    }

    private static Object listField(Object codec) {
        try {
            return Reflect.getField(codec, "byId");
        } catch (IllegalStateException missing) {
            // Fallback for a renamed dispatch field: use the only List field.
            for (Field field : codec.getClass().getDeclaredFields()) {
                if (List.class.isAssignableFrom(field.getType())) {
                    try {
                        field.setAccessible(true);
                        return field.get(codec);
                    } catch (ReflectiveOperationException ignored) {
                        return null;
                    }
                }
            }
            return null;
        }
    }

    private static int peekVarInt(ByteBuf buffer) {
        int index = buffer.readerIndex();
        int end = buffer.writerIndex();
        int value = 0;
        int shift = 0;
        for (int i = 0; i < 5; i++) {
            int position = index + i;
            if (position >= end) {
                return -1;
            }
            int current = buffer.getByte(position) & 0xFF;
            value |= (current & 0x7F) << shift;
            if ((current & 0x80) == 0) {
                return value;
            }
            shift += 7;
        }
        return -1;
    }

    private void fail(Object msg, String check, String detail) {
        ReferenceCountUtil.release(msg);
        if (session.beginClosing()) {
            runtime.handleViolation(session, check, detail, true);
        }
    }

    private enum ItemKind {
        CONTAINER_CLICK("container-click"),
        CREATIVE_SLOT("creative-slot");

        private final String label;

        ItemKind(String label) {
            this.label = label;
        }
    }

    private record Targets(int clickId, int creativeId) {
        private static final Targets NONE = new Targets(-1, -1);

        private ItemKind byId(int packetId) {
            if (packetId == clickId) {
                return ItemKind.CONTAINER_CLICK;
            }
            if (packetId == creativeId) {
                return ItemKind.CREATIVE_SLOT;
            }
            return null;
        }
    }
}
