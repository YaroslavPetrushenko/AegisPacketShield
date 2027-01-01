package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import dev.aegisps.util.Reflect;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Maps serverbound packet class names to rate-limit keys and validates field
 * sizes before the vanilla handler sees the packet. All NMS access goes through
 * reflection, so the plugin builds and runs against the Paper API without
 * linking server internals.
 */
public final class PacketInspector {
    private static final Map<String, String> RATE_LIMIT_KEYS = buildRateLimitKeys();

    private PacketInspector() {
    }

    private static Map<String, String> buildRateLimitKeys() {
        Map<String, String> map = new HashMap<>();
        map.put("ServerboundChatPacket", "chat");
        map.put("ServerboundChatCommandPacket", "command");
        map.put("ServerboundChatCommandSignedPacket", "command");
        map.put("ServerboundCommandSuggestionPacket", "command-suggestions");
        map.put("ServerboundCustomPayloadPacket", "custom-payload");
        map.put("ServerboundContainerClickPacket", "container-click");
        map.put("ServerboundContainerButtonClickPacket", "container-button");
        map.put("ServerboundPlaceRecipePacket", "place-recipe");
        map.put("ServerboundRecipeBookChangeSettingsPacket", "recipe-book");
        map.put("ServerboundRecipeBookSeenRecipePacket", "recipe-book");
        map.put("ServerboundEditBookPacket", "edit-book");
        map.put("ServerboundSetCreativeModeSlotPacket", "creative-slot");
        map.put("ServerboundUseItemPacket", "use-item");
        map.put("ServerboundUseItemOnPacket", "use-item");
        map.put("ServerboundPlayerActionPacket", "player-action");
        map.put("ServerboundPlayerCommandPacket", "player-command");
        map.put("ServerboundPlayerInputPacket", "player-input");
        map.put("ServerboundInteractPacket", "interact");
        map.put("ServerboundMovePlayerPacket", "movement");
        map.put("ServerboundMoveVehiclePacket", "vehicle");
        map.put("ServerboundPaddleBoatPacket", "vehicle");
        map.put("ServerboundSwingPacket", "swing");
        map.put("ServerboundKeepAlivePacket", "keep-alive");
        map.put("ServerboundPongPacket", "pong");
        map.put("ServerboundSetCarriedItemPacket", "set-carried-item");
        map.put("ServerboundRenameItemPacket", "rename-item");
        map.put("ServerboundSignUpdatePacket", "sign-update");
        map.put("ServerboundSetCommandBlockPacket", "command-block");
        map.put("ServerboundSetCommandMinecartPacket", "command-block");
        map.put("ServerboundSetStructureBlockPacket", "structure-block");
        map.put("ServerboundSetBeaconPacket", "beacon");
        map.put("ServerboundSetJigsawBlockPacket", "jigsaw");
        map.put("ServerboundJigsawGeneratePacket", "jigsaw");
        map.put("ServerboundClientCommandPacket", "client-command");
        map.put("ServerboundChatAckPacket", "chat-ack");
        map.put("ServerboundChatSessionUpdatePacket", "chat-session");
        map.put("ServerboundResourcePackPacket", "resource-pack");
        map.put("ServerboundCookieResponsePacket", "cookie");
        map.put("ServerboundClientInformationPacket", "client-information");
        map.put("ServerboundCustomQueryAnswerPacket", "custom-query");
        return Map.copyOf(map);
    }

    public static String rateLimitKey(String packetClassName) {
        return RATE_LIMIT_KEYS.get(baseName(packetClassName));
    }

    /**
     * Nested packet implementations such as {@code ServerboundMovePlayerPacket$Pos}
     * must be classified by their outer packet type.
     */
    static String baseName(String packetClassName) {
        int nested = packetClassName.indexOf('$');
        return nested > 0 ? packetClassName.substring(0, nested) : packetClassName;
    }

    public record Violation(String check, String detail) {
    }

    /**
     * Validates payload size limits. Rate limits are handled separately and do
     * not require reflection.
     *
     * @return a violation, or {@code null} when the packet is within policy
     */
    public static Violation validate(String packetName, Object packet, Settings settings) {
        Settings.PayloadLimits limits = settings.packetGuard().payloadLimits();
        Settings.CommandRulesConfig commandRules = settings.packetGuard().commandRules();
        return switch (baseName(packetName)) {
            case "ServerboundChatPacket" -> checkLength("chat", string(packet, "message"), limits.chatChars());
            case "ServerboundChatCommandPacket", "ServerboundChatCommandSignedPacket" -> {
                String command = string(packet, "command");
                Violation length = checkLength("command", command, limits.commandChars());
                yield length != null ? length : commandRuleViolation(
                        CommandRuleMatcher.matchCommand(command, commandRules));
            }
            case "ServerboundCommandSuggestionPacket" -> {
                String suggestion = stringAny(packet, "getCommand", "command");
                Violation length = checkLength("command-suggestion", suggestion,
                        limits.suggestionChars());
                yield length != null ? length : commandRuleViolation(
                        CommandRuleMatcher.matchTab(suggestion, commandRules));
            }
            case "ServerboundRenameItemPacket" ->
                    checkLength("rename-item", string(packet, "getName"), limits.renameChars());
            case "ServerboundSignUpdatePacket" -> validateSign(packet, limits.signLineChars());
            case "ServerboundSetCommandBlockPacket", "ServerboundSetCommandMinecartPacket" ->
                    checkLength("command-block", string(packet, "getCommand"), limits.commandBlockChars());
            case "ServerboundSetStructureBlockPacket" -> validateStructure(packet, limits);
            case "ServerboundSetJigsawBlockPacket" -> validateJigsaw(packet, limits);
            case "ServerboundPlaceRecipePacket" ->
                    validateRecipe("place-recipe", Reflect.callAny(packet, "getRecipe", "recipe"),
                            limits.recipeIdChars());
            case "ServerboundRecipeBookSeenRecipePacket" ->
                    validateRecipe("recipe-book", Reflect.callAny(packet, "getRecipe", "recipe"),
                            limits.recipeIdChars());
            case "ServerboundCookieResponsePacket" -> validateCookie(packet, limits);
            case "ServerboundEditBookPacket" -> validateBook(packet, limits);
            case "ServerboundContainerClickPacket" -> validateContainerClick(packet, limits, settings);
            case "ServerboundSetCreativeModeSlotPacket" -> validateCreativeSlot(packet, settings);
            case "ServerboundCustomPayloadPacket" -> validateCustomPayload(packet, limits);
            default -> null;
        };
    }

    private static Violation checkLength(String check, String value, int max) {
        int length = value == null ? 0 : value.length();
        if (length > max) {
            return new Violation(check + "-length", "length " + length + " > " + max);
        }
        return null;
    }

    private static Violation commandRuleViolation(CommandRuleMatcher.Match match) {
        return match == null ? null : new Violation(match.check(), match.detail());
    }

    private static Violation validateSign(Object packet, int maxLineChars) {
        String[] lines = lines(packet);
        if (lines == null) {
            return null;
        }
        for (int i = 0; i < lines.length; i++) {
            int length = lines[i] == null ? 0 : lines[i].length();
            if (length > maxLineChars) {
                return new Violation("sign-line-length",
                        "line " + (i + 1) + ": length " + length + " > " + maxLineChars);
            }
        }
        return null;
    }

    private static Violation validateBook(Object packet, Settings.PayloadLimits limits) {
        @SuppressWarnings("unchecked")
        List<String> pages = (List<String>) Reflect.call(packet, "pages");
        if (pages != null) {
            if (pages.size() > limits.bookPages()) {
                return new Violation("book-pages", "pages " + pages.size() + " > " + limits.bookPages());
            }
            long total = 0;
            for (int i = 0; i < pages.size(); i++) {
                String page = pages.get(i);
                int length = page == null ? 0 : page.length();
                if (length > limits.bookPageChars()) {
                    return new Violation("book-page-length",
                            "page " + (i + 1) + ": length " + length + " > " + limits.bookPageChars());
                }
                total += length;
            }
            if (total > limits.bookTotalChars()) {
                return new Violation("book-total-length", "characters " + total + " > " + limits.bookTotalChars());
            }
        }
        Object titleObject = Reflect.call(packet, "title");
        if (titleObject instanceof Optional<?> optional && optional.isPresent() && optional.get() != null) {
            int length = optional.get().toString().length();
            if (length > limits.bookTitleChars()) {
                return new Violation("book-title-length",
                        "title: length " + length + " > " + limits.bookTitleChars());
            }
        }
        return null;
    }

    private static Violation validateStructure(Object packet, Settings.PayloadLimits limits) {
        Violation name = checkLength("structure-name",
                stringAny(packet, "getName", "name"), limits.structureNameChars());
        if (name != null) {
            return name;
        }
        return checkLength("structure-metadata",
                stringAny(packet, "getData", "data"), limits.structureMetadataChars());
    }

    private static Violation validateJigsaw(Object packet, Settings.PayloadLimits limits) {
        Violation name = checkLength("jigsaw-name",
                stringAny(packet, "getName", "name"), limits.jigsawNameChars());
        if (name != null) {
            return name;
        }
        Violation target = checkLength("jigsaw-target",
                stringAny(packet, "getTarget", "target"), limits.jigsawTargetChars());
        if (target != null) {
            return target;
        }
        Violation pool = checkLength("jigsaw-pool",
                stringAny(packet, "getPool", "pool"), limits.jigsawPoolChars());
        if (pool != null) {
            return pool;
        }
        return checkLength("jigsaw-final-state",
                stringAny(packet, "getFinalState", "finalState"), limits.jigsawFinalStateChars());
    }

    private static Violation validateRecipe(String check, Object recipe, int maxChars) {
        return checkLength(check, recipeName(recipe), maxChars);
    }

    private static String recipeName(Object recipe) {
        if (recipe == null || recipe instanceof Number
                || recipe.getClass().getSimpleName().contains("RecipeDisplayId")) {
            return null;
        }
        return recipe.toString();
    }

    private static Violation validateCookie(Object packet, Settings.PayloadLimits limits) {
        Violation key = checkLength("cookie-key",
                stringAny(packet, "key", "getKey"), limits.cookieKeyChars());
        if (key != null) {
            return key;
        }
        Object payload = Reflect.callAny(packet, "payload", "getPayload");
        if (payload instanceof byte[] bytes && bytes.length > limits.cookiePayloadBytes()) {
            return new Violation("cookie-payload-length",
                    "bytes " + bytes.length + " > " + limits.cookiePayloadBytes());
        }
        return null;
    }

    private static Violation validateContainerClick(
            Object packet,
            Settings.PayloadLimits limits,
            Settings settings
    ) {
        Object changed = Reflect.callAny(packet, "getChangedSlots", "changedSlots");
        int slots = -1;
        if (changed instanceof Map<?, ?> map) {
            slots = map.size();
        } else if (changed instanceof java.util.Collection<?> collection) {
            slots = collection.size();
        } else if (changed != null) {
            slots = ((Number) Reflect.call(changed, "size")).intValue();
        }
        if (slots > limits.containerClickSlots()) {
            return new Violation("container-click-slots",
                    "changed slots " + slots + " > " + limits.containerClickSlots());
        }
        List<Object> items = new ArrayList<>();
        Object carried = tryCallAny(packet, "getCarriedItem", "carriedItem",
                "getCarriedItemStack", "carriedItemStack");
        if (carried != null && carried != MISSING) {
            items.add(carried);
        }
        if (changed instanceof Map<?, ?> map) {
            for (Object item : map.values()) {
                if (item != null) {
                    items.add(item);
                }
            }
        } else if (changed instanceof java.util.Collection<?> collection) {
            for (Object item : collection) {
                if (item != null) {
                    items.add(item);
                }
            }
        }
        return itemViolation(ItemStructureGuard.validate(
                items, settings.packetGuard().itemGuard()));
    }

    private static Violation validateCreativeSlot(Object packet, Settings settings) {
        Object item = tryCallAny(packet, "getItemStack", "itemStack", "getItem", "item");
        if (item == null || item == MISSING) {
            return null;
        }
        return itemViolation(ItemStructureGuard.validateItem(
                item, settings.packetGuard().itemGuard()));
    }

    private static Violation itemViolation(ItemStructureGuard.Violation violation) {
        return violation == null
                ? null
                : new Violation(violation.check(), violation.detail());
    }

    private static Violation validateCustomPayload(Object packet, Settings.PayloadLimits limits) {
        Object payload = Reflect.call(packet, "payload");
        PayloadInfo info = inspectPayload(payload);
        String channel = info.channel();
        Set<String> blocked = limits.blockedCustomChannels();
        if (blocked.contains(channel.toLowerCase(Locale.ROOT))) {
            return new Violation("custom-channel", "channel " + channel + " is blocked");
        }
        if (info.brandChars() >= 0) {
            if (info.brandChars() > limits.customPayloadBrandChars()) {
                return new Violation("custom-brand-length",
                        "brand: length " + info.brandChars() + " > " + limits.customPayloadBrandChars());
            }
        }
        if (info.bytes() > limits.customPayloadBytes()) {
            return new Violation("custom-payload-length",
                    "channel " + channel + ": " + info.bytes() + " B > " + limits.customPayloadBytes() + " B");
        }
        return null;
    }

    private record PayloadInfo(String channel, long bytes, int brandChars) {
    }

    private static PayloadInfo inspectPayload(Object payload) {
        String channel = channelOf(payload);
        long bytes = payloadBytes(payload);
        int brandChars = -1;
        if ("minecraft:brand".equalsIgnoreCase(channel)) {
            if (payload.getClass().getSimpleName().equals("BrandPayload")) {
                Object brand = Reflect.call(payload, "brand");
                brandChars = brand == null ? 0 : brand.toString().length();
            } else {
                Object data = Reflect.call(payload, "data");
                if (data instanceof ByteBuf buffer) {
                    brandChars = brandChars(buffer);
                } else if (data instanceof byte[] brandData) {
                    brandChars = brandChars(brandData);
                }
            }
        }
        return new PayloadInfo(channel, bytes, brandChars);
    }

    /**
     * Serverbound custom payloads are decoded by Paper 1.21.1 as
     * {@code DiscardedPayload} for every channel, including {@code minecraft:brand}.
     * The brand data is still a Minecraft string (VarInt byte length + UTF-8), so
     * the configured character limit must be checked from that buffer. The buffer
     * is read without moving its indices.
     *
     * @return decoded character length, or -1 when the buffer is not a complete
     *         Minecraft string
     */
    static int brandChars(ByteBuf data) {
        int start = data.readerIndex();
        int available = data.readableBytes();
        int value = 0;
        int shift = 0;
        int prefixLength = -1;
        for (int i = 0; i < Math.min(5, available); i++) {
            int current = data.getByte(start + i) & 0xFF;
            value |= (current & 0x7F) << shift;
            if ((current & 0x80) == 0) {
                prefixLength = i + 1;
                break;
            }
            shift += 7;
        }
        if (prefixLength < 0 || value < 0 || value > available - prefixLength) {
            return -1;
        }
        byte[] bytes = new byte[value];
        data.getBytes(start + prefixLength, bytes);
        return new String(bytes, StandardCharsets.UTF_8).length();
    }

    /**
     * Newer Paper/Folia payload records (for example 1.21.11+) expose
     * custom-payload data as a byte array rather than a Netty ByteBuf.
     */
    static int brandChars(byte[] data) {
        if (data == null) {
            return -1;
        }
        ByteBuf buffer = Unpooled.wrappedBuffer(data);
        try {
            return brandChars(buffer);
        } finally {
            buffer.release();
        }
    }

    private static String channelOf(Object payload) {
        Object type = Reflect.call(payload, "type");
        Object id = Reflect.call(type, "id");
        return String.valueOf(id);
    }

    private static long payloadBytes(Object payload) {
        if (!payload.getClass().isRecord()) {
            return 0L;
        }
        long bytes = 0L;
        for (RecordComponent component : payload.getClass().getRecordComponents()) {
            Object value;
            try {
                value = component.getAccessor().invoke(payload);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot read payload component " + component.getName(), e);
            }
            if (value instanceof ByteBuf buffer) {
                bytes += buffer.readableBytes();
            } else if (value instanceof byte[] array) {
                bytes += array.length;
            } else if (value instanceof CharSequence text) {
                bytes += text.length();
            }
        }
        return bytes;
    }

    /**
     * Compact, content-free packet description for /aps debug. Chat messages,
     * commands and book contents are never written to the log.
     */
    public static String describe(String packetName, Object packet) {
        try {
            return switch (baseName(packetName)) {
                case "ServerboundChatPacket" -> "chars=" + length(string(packet, "message"));
                case "ServerboundChatCommandPacket", "ServerboundChatCommandSignedPacket" ->
                        "chars=" + length(string(packet, "command"));
                case "ServerboundCommandSuggestionPacket" ->
                        "chars=" + length(stringAny(packet, "getCommand", "command"));
                case "ServerboundRenameItemPacket" -> "chars=" + length(string(packet, "getName"));
                case "ServerboundSetCommandBlockPacket", "ServerboundSetCommandMinecartPacket" ->
                        "chars=" + length(string(packet, "getCommand"));
                case "ServerboundSetStructureBlockPacket" ->
                        "name=" + length(stringAny(packet, "getName", "name"))
                                + ",metadata=" + length(stringAny(packet, "getData", "data"));
                case "ServerboundSetJigsawBlockPacket" ->
                        "name=" + length(stringAny(packet, "getName", "name"))
                                + ",target=" + length(stringAny(packet, "getTarget", "target"))
                                + ",pool=" + length(stringAny(packet, "getPool", "pool"))
                                + ",final-state=" + length(stringAny(packet, "getFinalState", "finalState"));
                case "ServerboundPlaceRecipePacket", "ServerboundRecipeBookSeenRecipePacket" -> {
                    String recipe = recipeName(Reflect.callAny(packet, "getRecipe", "recipe"));
                    yield recipe == null ? "recipe=numeric-or-none" : "recipe-chars=" + recipe.length();
                }
                case "ServerboundCookieResponsePacket" -> {
                    Object payload = Reflect.callAny(packet, "payload", "getPayload");
                    yield "key=" + length(stringAny(packet, "key", "getKey"))
                            + ",bytes=" + (payload instanceof byte[] bytes ? bytes.length : 0);
                }
                case "ServerboundSignUpdatePacket" -> describeSign(packet);
                case "ServerboundEditBookPacket" -> describeBook(packet);
                case "ServerboundContainerClickPacket" -> {
                    Object changed = Reflect.callAny(packet, "getChangedSlots", "changedSlots");
                    yield "changed-slots=" + (changed instanceof Map<?, ?> map ? map.size() : "?");
                }
                case "ServerboundCustomPayloadPacket" -> describePayload(Reflect.call(packet, "payload"));
                default -> "";
            };
        } catch (RuntimeException e) {
            return "unavailable";
        }
    }

    private static String describeSign(Object packet) {
        String[] lines = lines(packet);
        if (lines == null) {
            return "lines=0";
        }
        int max = 0;
        for (String line : lines) {
            max = Math.max(max, length(line));
        }
        return "lines=" + lines.length + ",max=" + max;
    }

    private static String describeBook(Object packet) {
        @SuppressWarnings("unchecked")
        List<String> pages = (List<String>) Reflect.call(packet, "pages");
        long total = 0;
        int max = 0;
        if (pages != null) {
            for (String page : pages) {
                int len = length(page);
                total += len;
                max = Math.max(max, len);
            }
        }
        return "pages=" + (pages == null ? 0 : pages.size()) + ",chars=" + total + ",max=" + max;
    }

    private static String describePayload(Object payload) {
        PayloadInfo info = inspectPayload(payload);
        if (info.brandChars() >= 0) {
            return "channel=" + info.channel() + ",chars=" + info.brandChars() + ",bytes=" + info.bytes();
        }
        return "channel=" + info.channel() + ",bytes=" + info.bytes();
    }

    private static String string(Object target, String method) {
        Object value = Reflect.call(target, method);
        return value == null ? null : value.toString();
    }

    private static String stringAny(Object target, String... methods) {
        Object value = Reflect.callAny(target, methods);
        return value == null ? null : value.toString();
    }

    private static final Object MISSING = new Object();

    private static Object tryCallAny(Object target, String... methods) {
        for (String method : methods) {
            try {
                return Reflect.call(target, method);
            } catch (IllegalStateException missing) {
                if (missing.getMessage() == null
                        || !missing.getMessage().startsWith("Method not found: ")) {
                    throw missing;
                }
            }
        }
        return MISSING;
    }

    private static String[] lines(Object packet) {
        Object value = Reflect.callAny(packet, "getLines", "lines");
        if (value == null) {
            return null;
        }
        if (value instanceof String[] array) {
            return array;
        }
        if (value instanceof List<?> list) {
            String[] result = new String[list.size()];
            for (int i = 0; i < result.length; i++) {
                Object line = list.get(i);
                result[i] = line == null ? null : line.toString();
            }
            return result;
        }
        throw new IllegalStateException("Unexpected sign lines type "
                + value.getClass().getName());
    }

    private static int length(String value) {
        return value == null ? 0 : value.length();
    }
}
