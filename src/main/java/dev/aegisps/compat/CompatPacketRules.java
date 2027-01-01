package dev.aegisps.compat;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientChatCommand;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientChatCommandUnsigned;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientChatMessage;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCookieResponse;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCraftRecipeRequest;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCreativeInventoryAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEditBook;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientNameItem;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPluginMessage;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientSetStructureBlock;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientSetDisplayedRecipe;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientTabComplete;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUpdateCommandBlock;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUpdateCommandBlockMinecart;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUpdateJigsawBlock;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUpdateSign;
import dev.aegisps.guard.CommandRuleMatcher;
import dev.aegisps.guard.ItemStructureGuard;
import dev.aegisps.config.Settings;
import com.github.retrooper.packetevents.protocol.item.ItemStack;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Version-independent packet-family mapping and payload validation using
 * PacketEvents wrappers. PacketEvents handles protocol differences between
 * 1.21.x releases and Spigot/Paper mappings.
 */
final class CompatPacketRules {
    private static final Map<String, String> RATE_KEYS = buildRateKeys();

    private CompatPacketRules() {
    }

    private static Map<String, String> buildRateKeys() {
        Map<String, String> map = new HashMap<>();
        map.put("CHAT_MESSAGE", "chat");
        map.put("CHAT_COMMAND", "command");
        map.put("CHAT_COMMAND_UNSIGNED", "command");
        map.put("TAB_COMPLETE", "command-suggestions");
        map.put("PLUGIN_MESSAGE", "custom-payload");
        map.put("CLICK_WINDOW", "container-click");
        map.put("CLICK_WINDOW_BUTTON", "container-button");
        map.put("CRAFT_RECIPE_REQUEST", "place-recipe");
        map.put("RECIPE_BOOK_DATA", "recipe-book");
        map.put("SET_RECIPE_BOOK_STATE", "recipe-book");
        map.put("SET_DISPLAYED_RECIPE", "recipe-book");
        map.put("EDIT_BOOK", "edit-book");
        map.put("CREATIVE_INVENTORY_ACTION", "creative-slot");
        map.put("USE_ITEM", "use-item");
        map.put("PLAYER_BLOCK_PLACEMENT", "use-item");
        map.put("PLAYER_DIGGING", "player-action");
        map.put("ENTITY_ACTION", "player-command");
        map.put("PLAYER_INPUT", "player-input");
        map.put("INTERACT_ENTITY", "interact");
        map.put("PLAYER_POSITION", "movement");
        map.put("PLAYER_POSITION_AND_ROTATION", "movement");
        map.put("PLAYER_ROTATION", "movement");
        map.put("PLAYER_FLYING", "movement");
        map.put("VEHICLE_MOVE", "vehicle");
        map.put("STEER_BOAT", "vehicle");
        map.put("STEER_VEHICLE", "vehicle");
        map.put("ANIMATION", "swing");
        map.put("PUNCH", "swing");
        map.put("KEEP_ALIVE", "keep-alive");
        map.put("PONG", "pong");
        map.put("HELD_ITEM_CHANGE", "set-carried-item");
        map.put("NAME_ITEM", "rename-item");
        map.put("UPDATE_SIGN", "sign-update");
        map.put("UPDATE_COMMAND_BLOCK", "command-block");
        map.put("UPDATE_COMMAND_BLOCK_MINECART", "command-block");
        map.put("UPDATE_STRUCTURE_BLOCK", "structure-block");
        map.put("SET_BEACON_EFFECT", "beacon");
        map.put("UPDATE_JIGSAW_BLOCK", "jigsaw");
        map.put("GENERATE_STRUCTURE", "jigsaw");
        map.put("CLIENT_STATUS", "client-command");
        map.put("CHAT_ACK", "chat-ack");
        map.put("CHAT_SESSION_UPDATE", "chat-session");
        map.put("RESOURCE_PACK_STATUS", "resource-pack");
        map.put("COOKIE_RESPONSE", "cookie");
        map.put("CLIENT_SETTINGS", "client-information");
        map.put("PLUGIN_RESPONSE", "custom-query");
        return Map.copyOf(map);
    }

    static String rateLimitKey(String packetName) {
        return RATE_KEYS.get(packetName);
    }

    record Violation(String check, String detail) {
    }

    static Violation validate(PacketReceiveEvent event, Settings settings) {
        Settings.PayloadLimits limits = settings.packetGuard().payloadLimits();
        return switch (event.getPacketName()) {
            case "CHAT_MESSAGE" -> checkLength("chat",
                    new WrapperPlayClientChatMessage(event).getMessage(), limits.chatChars());
            case "CHAT_COMMAND" -> validateCommand(
                    new WrapperPlayClientChatCommand(event).getCommand(), settings);
            case "CHAT_COMMAND_UNSIGNED" -> validateCommand(
                    new WrapperPlayClientChatCommandUnsigned(event).getCommand(), settings);
            case "TAB_COMPLETE" -> validateTabComplete(
                    new WrapperPlayClientTabComplete(event).getText(), settings);
            case "NAME_ITEM" -> checkLength("rename-item",
                    new WrapperPlayClientNameItem(event).getItemName(), limits.renameChars());
            case "UPDATE_SIGN" -> validateSign(new WrapperPlayClientUpdateSign(event).getTextLines(),
                    limits.signLineChars());
            case "UPDATE_COMMAND_BLOCK" -> checkLength("command-block",
                    new WrapperPlayClientUpdateCommandBlock(event).getCommand(), limits.commandBlockChars());
            case "UPDATE_COMMAND_BLOCK_MINECART" -> checkLength("command-block",
                    new WrapperPlayClientUpdateCommandBlockMinecart(event).getCommand(), limits.commandBlockChars());
            case "UPDATE_STRUCTURE_BLOCK" -> {
                WrapperPlayClientSetStructureBlock wrapper = new WrapperPlayClientSetStructureBlock(event);
                yield validateStructure(wrapper.getName(), wrapper.getData(), limits);
            }
            case "UPDATE_JIGSAW_BLOCK" -> {
                WrapperPlayClientUpdateJigsawBlock wrapper = new WrapperPlayClientUpdateJigsawBlock(event);
                yield validateJigsaw(
                        resourceString(wrapper.getName()),
                        wrapper.getTarget().map(CompatPacketRules::resourceString).orElse(null),
                        resourceString(wrapper.getPool()),
                        wrapper.getFinalState(),
                        limits);
            }
            case "CRAFT_RECIPE_REQUEST" -> validateRecipe("place-recipe",
                    resourceString(new WrapperPlayClientCraftRecipeRequest(event).getRecipeKey()),
                    limits.recipeIdChars());
            case "SET_DISPLAYED_RECIPE" -> validateRecipe("recipe-book",
                    resourceString(new WrapperPlayClientSetDisplayedRecipe(event).getRecipe()),
                    limits.recipeIdChars());
            case "COOKIE_RESPONSE" -> {
                WrapperPlayClientCookieResponse wrapper = new WrapperPlayClientCookieResponse(event);
                yield validateCookie(resourceString(wrapper.getKey()), wrapper.getPayload(), limits);
            }
            case "EDIT_BOOK" -> validateBook(new WrapperPlayClientEditBook(event), limits);
            case "CLICK_WINDOW" -> validateClickWindow(new WrapperPlayClientClickWindow(event), settings);
            case "CREATIVE_INVENTORY_ACTION" -> validateCreativeInventoryAction(
                    new WrapperPlayClientCreativeInventoryAction(event), settings);
            case "PLUGIN_MESSAGE" -> validatePluginMessage(new WrapperPlayClientPluginMessage(event), limits);
            default -> null;
        };
    }

    private static Violation checkLength(String check, String value, int max) {
        int length = value == null ? 0 : value.length();
        return length > max
                ? new Violation(check + "-length", "length " + length + " > " + max)
                : null;
    }

    static Violation validateCommand(String command, Settings settings) {
        Violation length = checkLength("command", command,
                settings.packetGuard().payloadLimits().commandChars());
        return length != null
                ? length
                : ruleViolation(CommandRuleMatcher.matchCommand(
                        command, settings.packetGuard().commandRules()));
    }

    static Violation validateTabComplete(String text, Settings settings) {
        Violation length = checkLength("command-suggestion", text,
                settings.packetGuard().payloadLimits().suggestionChars());
        return length != null
                ? length
                : ruleViolation(CommandRuleMatcher.matchTab(
                        text, settings.packetGuard().commandRules()));
    }

    private static Violation ruleViolation(CommandRuleMatcher.Match match) {
        return match == null ? null : new Violation(match.check(), match.detail());
    }

    static Violation validateStructure(String name, String metadata, Settings.PayloadLimits limits) {
        Violation nameViolation = checkLength("structure-name", name, limits.structureNameChars());
        return nameViolation != null
                ? nameViolation
                : checkLength("structure-metadata", metadata, limits.structureMetadataChars());
    }

    static Violation validateJigsaw(
            String name,
            String target,
            String pool,
            String finalState,
            Settings.PayloadLimits limits
    ) {
        Violation nameViolation = checkLength("jigsaw-name", name, limits.jigsawNameChars());
        if (nameViolation != null) {
            return nameViolation;
        }
        Violation targetViolation = checkLength("jigsaw-target", target, limits.jigsawTargetChars());
        if (targetViolation != null) {
            return targetViolation;
        }
        Violation poolViolation = checkLength("jigsaw-pool", pool, limits.jigsawPoolChars());
        return poolViolation != null
                ? poolViolation
                : checkLength("jigsaw-final-state", finalState, limits.jigsawFinalStateChars());
    }

    private static String resourceString(ResourceLocation resource) {
        return resource == null ? null : resource.toString();
    }

    static Violation validateRecipe(String check, String recipe, int maxChars) {
        return checkLength(check, recipe, maxChars);
    }

    static Violation validateCookie(String key, byte[] payload, Settings.PayloadLimits limits) {
        Violation keyViolation = checkLength("cookie-key", key, limits.cookieKeyChars());
        if (keyViolation != null) {
            return keyViolation;
        }
        int bytes = payload == null ? 0 : payload.length;
        if (bytes > limits.cookiePayloadBytes()) {
            return new Violation("cookie-payload-length",
                    "bytes " + bytes + " > " + limits.cookiePayloadBytes());
        }
        return null;
    }

    private static Violation validateSign(String[] lines, int maxLineChars) {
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

    private static Violation validateBook(WrapperPlayClientEditBook wrapper, Settings.PayloadLimits limits) {
        List<String> pages = wrapper.getPages();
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
                return new Violation("book-total-length",
                        "characters " + total + " > " + limits.bookTotalChars());
            }
        }
        String title = wrapper.getTitle();
        int titleLength = title == null ? 0 : title.length();
        if (titleLength > limits.bookTitleChars()) {
            return new Violation("book-title-length",
                    "title: length " + titleLength + " > " + limits.bookTitleChars());
        }
        return null;
    }

    private static Violation validateClickWindow(WrapperPlayClientClickWindow wrapper, Settings settings) {
        Settings.PayloadLimits limits = settings.packetGuard().payloadLimits();
        int slots = wrapper.getSlots().map(Map::size).orElse(0);
        if (slots > limits.containerClickSlots()) {
            return new Violation("container-click-slots",
                    "changed slots " + slots + " > " + limits.containerClickSlots());
        }
        List<ItemStack> items = new ArrayList<>();
        wrapper.getSlots().ifPresent(map -> {
            for (ItemStack item : map.values()) {
                if (item != null) {
                    items.add(item);
                }
            }
        });
        ItemStack carried = wrapper.getCarriedItemStack();
        if (carried != null) {
            items.add(carried);
        }
        return itemViolation(ItemStructureGuard.validate(
                items, settings.packetGuard().itemGuard()));
    }

    private static Violation validateCreativeInventoryAction(
            WrapperPlayClientCreativeInventoryAction wrapper,
            Settings settings
    ) {
        return itemViolation(ItemStructureGuard.validateItem(
                wrapper.getItemStack(), settings.packetGuard().itemGuard()));
    }

    private static Violation itemViolation(ItemStructureGuard.Violation violation) {
        return violation == null
                ? null
                : new Violation(violation.check(), violation.detail());
    }

    private static Violation validatePluginMessage(WrapperPlayClientPluginMessage wrapper, Settings.PayloadLimits limits) {
        String channel = wrapper.getChannelName() == null ? "" : wrapper.getChannelName();
        if (limits.blockedCustomChannels().contains(channel.toLowerCase(Locale.ROOT))) {
            return new Violation("custom-channel", "channel " + channel + " is blocked");
        }
        byte[] data = wrapper.getData();
        int bytes = data == null ? 0 : data.length;
        if ("minecraft:brand".equalsIgnoreCase(channel)) {
            int brandChars = brandChars(data == null ? new byte[0] : data);
            if (brandChars >= 0 && brandChars > limits.customPayloadBrandChars()) {
                return new Violation("custom-brand-length",
                        "brand: length " + brandChars + " > " + limits.customPayloadBrandChars());
            }
        }
        if (bytes > limits.customPayloadBytes()) {
            return new Violation("custom-payload-length",
                    "channel " + channel + ": " + bytes + " B > " + limits.customPayloadBytes() + " B");
        }
        return null;
    }

    /** Decodes a Minecraft string's character length without allocating a ByteBuf. */
    static int brandChars(byte[] data) {
        int value = 0;
        int shift = 0;
        int prefixLength = -1;
        for (int i = 0; i < Math.min(5, data.length); i++) {
            int current = data[i] & 0xFF;
            value |= (current & 0x7F) << shift;
            if ((current & 0x80) == 0) {
                prefixLength = i + 1;
                break;
            }
            shift += 7;
        }
        if (prefixLength < 0 || value < 0 || value > data.length - prefixLength) {
            return -1;
        }
        return new String(data, prefixLength, value, StandardCharsets.UTF_8).length();
    }
}
