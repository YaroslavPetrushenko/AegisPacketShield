package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketInspectorTest {
    @Test
    void movementSubclassesUseTheMovementRateLimit() {
        assertEquals("movement", PacketInspector.rateLimitKey("ServerboundMovePlayerPacket"));
        assertEquals("movement", PacketInspector.rateLimitKey("ServerboundMovePlayerPacket$Pos"));
        assertEquals("movement", PacketInspector.rateLimitKey("ServerboundMovePlayerPacket$PosRot"));
        assertEquals("movement", PacketInspector.rateLimitKey("ServerboundMovePlayerPacket$Rot"));
        assertEquals("movement", PacketInspector.rateLimitKey("ServerboundMovePlayerPacket$StatusOnly"));
    }

    @Test
    void nestedAndUnknownPacketsAreClassifiedSafely() {
        assertEquals("chat", PacketInspector.rateLimitKey("ServerboundChatPacket"));
        assertEquals("container-click", PacketInspector.rateLimitKey("ServerboundContainerClickPacket$1"));
        assertNull(PacketInspector.rateLimitKey("ServerboundUnknownPacket$Nested"));
        assertNull(PacketInspector.rateLimitKey("clientbound/minecraft:custom"));
    }

    @Test
    void brandLimitCountsCharactersNotUtf8Bytes() {
        assertEquals(7, PacketInspector.brandChars(encodedBrand("vanilla")));
        assertEquals(128, PacketInspector.brandChars(encodedBrand("B".repeat(128))));
        assertEquals(129, PacketInspector.brandChars(encodedBrand("B".repeat(129))));
        assertEquals(128, PacketInspector.brandChars(encodedBrand("\u00E9".repeat(128))));
    }

    @Test
    void malformedBrandBuffersAreRejectedByTheHelper() {
        ByteBuf truncated = Unpooled.buffer().writeByte(0x05).writeByte('A');
        assertEquals(-1, PacketInspector.brandChars(truncated));
        ByteBuf empty = Unpooled.buffer();
        assertEquals(-1, PacketInspector.brandChars(empty));
        ByteBuf noTerminator = Unpooled.buffer().writeBytes(new byte[]{(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80});
        assertEquals(-1, PacketInspector.brandChars(noTerminator));
        ByteBuf negative = Unpooled.buffer().writeBytes(new byte[]{(byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 0x0f, 0x41});
        assertEquals(-1, PacketInspector.brandChars(negative));
    }

    @Test
    void byteArrayBrandDataFromNewerServerVersionsIsSupported() {
        assertEquals(128, PacketInspector.brandChars(encodedBrandBytes("B".repeat(128))));
        assertEquals(129, PacketInspector.brandChars(encodedBrandBytes("B".repeat(129))));
        assertEquals(-1, PacketInspector.brandChars((byte[]) null));
        assertEquals(-1, PacketInspector.brandChars(new byte[]{0x05, 'A'}));
    }

    @Test
    void commandSuggestionUsesLegacyOrRecordAccessor() throws Exception {
        Settings settings = defaultSettings();
        String oversized = "s".repeat(513);
        PacketInspector.Violation legacy = PacketInspector.validate(
                "ServerboundCommandSuggestionPacket", new LegacyCommandSuggestion("s".repeat(512)), settings);
        assertNull(legacy);
        PacketInspector.Violation oldName = PacketInspector.validate(
                "ServerboundCommandSuggestionPacket", new LegacyCommandSuggestion(oversized), settings);
        assertEquals("command-suggestion-length", oldName.check());
        PacketInspector.Violation recordName = PacketInspector.validate(
                "ServerboundCommandSuggestionPacket", new RecordCommandSuggestion(oversized), settings);
        assertEquals("command-suggestion-length", recordName.check());
    }

    @Test
    void commandAndTabContentRulesRunAfterLengthChecks() throws Exception {
        Settings settings = defaultSettings();
        PacketInspector.Violation command = PacketInspector.validate(
                "ServerboundChatCommandPacket",
                new FakeChatCommand("  mv   HELP   ^ topsecret"), settings);
        assertNotNull(command);
        assertEquals("command-denied", command.check());
        assertEquals("matched blocked command prefix /mv help ^", command.detail());
        assertFalse(command.detail().contains("topsecret"));

        assertNull(PacketInspector.validate(
                "ServerboundChatCommandPacket",
                new FakeChatCommand("execute if entity @s run say hi"), settings));

        PacketInspector.Violation tab = PacketInspector.validate(
                "ServerboundCommandSuggestionPacket",
                new RecordCommandSuggestion("//CALC 1+1"), settings);
        assertNotNull(tab);
        assertEquals("command-suggestion-denied", tab.check());
        assertTrue(tab.detail().contains("//calc "));

        PacketInspector.Violation lengthFirst = PacketInspector.validate(
                "ServerboundChatCommandPacket",
                new FakeChatCommand("//calc " + "x".repeat(2000)), settings);
        assertNotNull(lengthFirst);
        assertEquals("command-length", lengthFirst.check());
    }

    @Test
    void signLinesSupportArrayAndListAccessors() throws Exception {
        Settings settings = defaultSettings();
        String oversized = "s".repeat(385);
        PacketInspector.Violation legacy = PacketInspector.validate(
                "ServerboundSignUpdatePacket", new LegacySign(new String[]{"ok", oversized}), settings);
        assertEquals("sign-line-length", legacy.check());
        PacketInspector.Violation record = PacketInspector.validate(
                "ServerboundSignUpdatePacket", new RecordSign(List.of("ok", oversized)), settings);
        assertEquals("sign-line-length", record.check());
    }

    @Test
    void containerClickSupportsLegacyAndRecordAccessors() throws Exception {
        Settings settings = defaultSettings();
        Map<Integer, String> changed = new HashMap<>();
        for (int i = 0; i < 65; i++) {
            changed.put(i, "slot");
        }
        PacketInspector.Violation legacy = PacketInspector.validate(
                "ServerboundContainerClickPacket", new LegacyContainerClick(changed), settings);
        assertEquals("container-click-slots", legacy.check());
        PacketInspector.Violation record = PacketInspector.validate(
                "ServerboundContainerClickPacket", new RecordContainerClick(changed), settings);
        assertEquals("container-click-slots", record.check());
    }

    @Test
    void containerClickAndCreativeSlotRunRecursiveItemGuard() throws Exception {
        Settings settings = defaultSettings();
        ProbeItemStack root = nestedItems(5);
        PacketInspector.Violation click = PacketInspector.validate(
                "ServerboundContainerClickPacket",
                new FakeItemClick(Map.of(0, root), new ProbeItemStack()), settings);
        assertNotNull(click);
        assertEquals("item-depth", click.check());

        PacketInspector.Violation creative = PacketInspector.validate(
                "ServerboundSetCreativeModeSlotPacket",
                new FakeCreativeSlot(36, root), settings);
        assertNotNull(creative);
        assertEquals("item-depth", creative.check());

        assertNull(PacketInspector.validate(
                "ServerboundSetCreativeModeSlotPacket",
                new FakeCreativeSlot(36, nestedItems(4)), settings));
    }

    private static ProbeItemStack nestedItems(int depth) {
        ProbeItemStack root = new ProbeItemStack();
        ProbeItemStack current = root;
        for (int i = 1; i < depth; i++) {
            ProbeItemStack child = new ProbeItemStack();
            current.component("minecraft:container", child);
            current = child;
        }
        return root;
    }

    @Test
    void structureAndJigsawPayloadLimitsSupportLegacyAndRecordAccessors() throws Exception {
        Settings settings = defaultSettings();
        String n128 = "n".repeat(128);
        String n129 = "n".repeat(129);
        String m128 = "m".repeat(128);
        String m129 = "m".repeat(129);
        String f2048 = "f".repeat(2048);
        String f2049 = "f".repeat(2049);

        assertNull(PacketInspector.validate(
                "ServerboundSetStructureBlockPacket", new LegacyStructure(n128, m128), settings));
        assertNull(PacketInspector.validate(
                "ServerboundSetStructureBlockPacket", new RecordStructure(n128, m128), settings));
        PacketInspector.Violation structureName = PacketInspector.validate(
                "ServerboundSetStructureBlockPacket", new LegacyStructure(n129, "ok"), settings);
        assertEquals("structure-name-length", structureName.check());
        PacketInspector.Violation structureMetadata = PacketInspector.validate(
                "ServerboundSetStructureBlockPacket", new RecordStructure("ok", m129), settings);
        assertEquals("structure-metadata-length", structureMetadata.check());

        assertNull(PacketInspector.validate(
                "ServerboundSetJigsawBlockPacket", new LegacyJigsaw(n128, n128, n128, f2048), settings));
        assertNull(PacketInspector.validate(
                "ServerboundSetJigsawBlockPacket", new RecordJigsaw(n128, n128, n128, f2048), settings));
        PacketInspector.Violation jigsawName = PacketInspector.validate(
                "ServerboundSetJigsawBlockPacket", new LegacyJigsaw(n129, "t", "p", "f"), settings);
        assertEquals("jigsaw-name-length", jigsawName.check());
        PacketInspector.Violation jigsawTarget = PacketInspector.validate(
                "ServerboundSetJigsawBlockPacket", new RecordJigsaw("n", n129, "p", "f"), settings);
        assertEquals("jigsaw-target-length", jigsawTarget.check());
        PacketInspector.Violation jigsawPool = PacketInspector.validate(
                "ServerboundSetJigsawBlockPacket", new LegacyJigsaw("n", "t", n129, "f"), settings);
        assertEquals("jigsaw-pool-length", jigsawPool.check());
        PacketInspector.Violation jigsawFinalState = PacketInspector.validate(
                "ServerboundSetJigsawBlockPacket", new RecordJigsaw("n", "t", "p", f2049), settings);
        assertEquals("jigsaw-final-state-length", jigsawFinalState.check());
    }

    @Test
    void recipeAndCookiePayloadLimitsSupportLegacyRecordAndNumericVariants() throws Exception {
        Settings settings = defaultSettings();
        String r128 = "r".repeat(128);
        String r129 = "r".repeat(129);

        assertNull(PacketInspector.validate(
                "ServerboundPlaceRecipePacket", new LegacyPlaceRecipe(r128), settings));
        assertNull(PacketInspector.validate(
                "ServerboundPlaceRecipePacket", new RecordPlaceRecipe(r128), settings));
        assertEquals("place-recipe-length", PacketInspector.validate(
                "ServerboundPlaceRecipePacket", new LegacyPlaceRecipe(r129), settings).check());
        assertNull(PacketInspector.validate(
                "ServerboundPlaceRecipePacket", new NumericRecipe(new RecipeDisplayId(42)), settings),
                "26.x numeric recipe display ids have no string length limit");

        assertNull(PacketInspector.validate(
                "ServerboundRecipeBookSeenRecipePacket", new LegacyRecipeBook(r128), settings));
        assertNull(PacketInspector.validate(
                "ServerboundRecipeBookSeenRecipePacket", new RecordRecipeBook(r128), settings));
        assertEquals("recipe-book-length", PacketInspector.validate(
                "ServerboundRecipeBookSeenRecipePacket", new RecordRecipeBook(r129), settings).check());

        String k128 = "k".repeat(128);
        String k129 = "k".repeat(129);
        byte[] p5120 = new byte[5120];
        byte[] p5121 = new byte[5121];
        assertNull(PacketInspector.validate(
                "ServerboundCookieResponsePacket", new LegacyCookie(k128, p5120), settings));
        assertNull(PacketInspector.validate(
                "ServerboundCookieResponsePacket", new RecordCookie(k128, p5120), settings));
        assertEquals("cookie-key-length", PacketInspector.validate(
                "ServerboundCookieResponsePacket", new LegacyCookie(k129, p5120), settings).check());
        assertEquals("cookie-payload-length", PacketInspector.validate(
                "ServerboundCookieResponsePacket", new RecordCookie(k128, p5121), settings).check());
    }

    private static Settings defaultSettings() throws Exception {
        try (InputStream stream = PacketInspectorTest.class.getResourceAsStream("/config.yml")) {
            String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return Settings.load(YamlConfiguration.loadConfiguration(new StringReader(text)));
        }
    }

    private record LegacyCommandSuggestion(String command) {
        public String getCommand() {
            return command;
        }
    }

    private record RecordCommandSuggestion(String command) {
    }

    private record FakeChatCommand(String command) {
    }

    private record LegacySign(String[] lines) {
        public String[] getLines() {
            return lines;
        }
    }

    private record RecordSign(List<String> lines) {
    }

    private record LegacyContainerClick(Map<Integer, String> slots) {
        public Map<Integer, String> getChangedSlots() {
            return slots;
        }
    }

    private record RecordContainerClick(Map<Integer, String> slots) {
        public Map<Integer, String> changedSlots() {
            return slots;
        }
    }

    private record LegacyStructure(String name, String data) {
        public String getName() {
            return name;
        }

        public String getData() {
            return data;
        }
    }

    private record RecordStructure(String name, String data) {
    }

    private record LegacyJigsaw(String name, String target, String pool, String finalState) {
        public String getName() {
            return name;
        }

        public String getTarget() {
            return target;
        }

        public String getPool() {
            return pool;
        }

        public String getFinalState() {
            return finalState;
        }
    }

    private record RecordJigsaw(String name, String target, String pool, String finalState) {
    }

    private record LegacyPlaceRecipe(String recipe) {
        public String getRecipe() {
            return recipe;
        }
    }

    private record RecordPlaceRecipe(String recipe) {
    }

    private record LegacyRecipeBook(String recipe) {
        public String getRecipe() {
            return recipe;
        }
    }

    private record RecordRecipeBook(String recipe) {
    }

    private record RecipeDisplayId(int id) {
    }

    private record NumericRecipe(RecipeDisplayId recipe) {
    }

    private record LegacyCookie(String key, byte[] payload) {
        public String getKey() {
            return key;
        }

        public byte[] getPayload() {
            return payload;
        }
    }

    private record RecordCookie(String key, byte[] payload) {
    }

    private record FakeItemClick(Map<Integer, Object> changed, Object carried) {
        public Map<Integer, Object> getChangedSlots() {
            return changed;
        }

        public Object getCarriedItem() {
            return carried;
        }
    }

    private record FakeCreativeSlot(int slot, Object itemStack) {
    }

    private static final class ProbeItemStack {
        private final Map<Object, Optional<Object>> components = new HashMap<>();

        public boolean isEmpty() {
            return false;
        }

        public Map<Object, Optional<Object>> getComponentsPatch() {
            return components;
        }

        void component(String name, Object value) {
            components.put(name, Optional.of(value));
        }
    }

    private static ByteBuf encodedBrand(String brand) {
        byte[] utf8 = brand.getBytes(StandardCharsets.UTF_8);
        ByteBuf buffer = Unpooled.buffer();
        writeVarInt(buffer, utf8.length);
        buffer.writeBytes(utf8);
        return buffer;
    }

    private static void writeVarInt(ByteBuf buffer, int value) {
        int current = value;
        while ((current & ~0x7F) != 0) {
            buffer.writeByte((current & 0x7F) | 0x80);
            current >>>= 7;
        }
        buffer.writeByte(current);
    }

    private static byte[] encodedBrandBytes(String brand) {
        byte[] utf8 = brand.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int current = utf8.length;
        while ((current & ~0x7F) != 0) {
            out.write((current & 0x7F) | 0x80);
            current >>>= 7;
        }
        out.write(current);
        out.writeBytes(utf8);
        return out.toByteArray();
    }
}
