package dev.aegisps.guard;

import com.github.retrooper.packetevents.protocol.nbt.NBTByteArray;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.nbt.NBTInt;
import com.github.retrooper.packetevents.protocol.nbt.NBTList;
import com.github.retrooper.packetevents.protocol.nbt.NBTString;
import dev.aegisps.config.Settings;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ItemStructureGuardTest {
    @Test
    void countsNonEmptyItemsAcrossTopLevelRootsAndIgnoresEmptyStacks() {
        FakeItemStack first = new FakeItemStack();
        FakeItemStack second = new FakeItemStack();
        FakeItemStack empty = new FakeItemStack();
        empty.empty = true;
        Settings.ItemGuardConfig limitTwo = config(4, 2, 64, 1800, 256,
                16, 8192, 128, 65536);
        assertNull(ItemStructureGuard.validate(List.of(first, empty, second), limitTwo));
        assertNull(ItemStructureGuard.validate(list(first, empty, empty), limitTwo));
        FakeItemStack third = new FakeItemStack();
        ItemStructureGuard.Violation violation = ItemStructureGuard.validate(
                List.of(first, second, third), limitTwo);
        assertNotNull(violation);
        assertEquals("item-count", violation.check());
    }

    @Test
    void itemDepthCountsNestedComponentItemsAndStopsAtBoundary() {
        FakeItemStack root = new FakeItemStack();
        FakeItemStack child = new FakeItemStack();
        FakeItemStack grandchild = new FakeItemStack();
        root.component("container", child);
        child.component("bundle", grandchild);
        Settings.ItemGuardConfig depthTwo = config(2, 100, 64, 1800, 256,
                16, 8192, 128, 65536);
        ItemStructureGuard.Violation violation = ItemStructureGuard.validateItem(root, depthTwo);
        assertNotNull(violation);
        assertEquals("item-depth", violation.check());

        Settings.ItemGuardConfig depthThree = config(3, 100, 64, 1800, 256,
                16, 8192, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(root, depthThree));
    }

    @Test
    void componentPatchCountIsBoundedPerItem() {
        FakeItemStack item = new FakeItemStack();
        item.component("one", new NBTString("1"));
        item.component("two", new NBTString("2"));
        Settings.ItemGuardConfig oneComponent = config(4, 100, 64, 1800, 256,
                16, 8192, 1, 65536);
        ItemStructureGuard.Violation violation = ItemStructureGuard.validateItem(item, oneComponent);
        assertNotNull(violation);
        assertEquals("item-components", violation.check());
        Settings.ItemGuardConfig twoComponents = config(4, 100, 64, 1800, 256,
                16, 8192, 2, 65536);
        assertNull(ItemStructureGuard.validateItem(item, twoComponents));
    }

    @Test
    void nbtDepthBoundaryAppliesToPacketEventsNbt() {
        NBTCompound depthThree = chain(3);
        Settings.ItemGuardConfig maxThree = config(4, 100, 3, 1800, 256,
                16, 8192, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(itemWith("custom_data", depthThree), maxThree));

        NBTCompound depthFour = chain(4);
        ItemStructureGuard.Violation violation = ItemStructureGuard.validateItem(
                itemWith("custom_data", depthFour), maxThree);
        assertNotNull(violation);
        assertEquals("item-nbt-depth", violation.check());
    }

    @Test
    void nbtElementBudgetCountsAllTagsInPacket() {
        NBTCompound root = new NBTCompound();
        root.setTag("a", new NBTString("one"));
        root.setTag("b", new NBTString("two"));
        Settings.ItemGuardConfig maxThree = config(4, 100, 64, 3, 256,
                16, 8192, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(itemWith("custom_data", root), maxThree));

        Settings.ItemGuardConfig maxTwo = config(4, 100, 64, 2, 256,
                16, 8192, 128, 65536);
        ItemStructureGuard.Violation violation = ItemStructureGuard.validateItem(
                itemWith("custom_data", root), maxTwo);
        assertNotNull(violation);
        assertEquals("item-nbt-elements", violation.check());
    }

    @Test
    void listAndArrayLengthsAreBounded() {
        NBTList<NBTString> list = NBTList.createStringList();
        list.addTag(new NBTString("a"));
        list.addTag(new NBTString("b"));
        Settings.ItemGuardConfig maxTwo = config(4, 100, 64, 1800, 2,
                16, 8192, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(itemWith("custom_data", wrap(list)), maxTwo));

        list.addTag(new NBTString("c"));
        ItemStructureGuard.Violation listViolation = ItemStructureGuard.validateItem(
                itemWith("custom_data", wrap(list)), maxTwo);
        assertNotNull(listViolation);
        assertEquals("item-list-elements", listViolation.check());

        Settings.ItemGuardConfig arrayMaxTwo = config(4, 100, 64, 1800, 2,
                16, 8192, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(
                itemWith("custom_data", wrap(new NBTByteArray(new byte[]{1, 2}))), arrayMaxTwo));
        ItemStructureGuard.Violation arrayViolation = ItemStructureGuard.validateItem(
                itemWith("custom_data", wrap(new NBTByteArray(new byte[]{1, 2, 3}))), arrayMaxTwo);
        assertNotNull(arrayViolation);
        assertEquals("item-list-elements", arrayViolation.check());
    }

    @Test
    void profilePropertiesAndBytesAreBounded() {
        FakeProfile profile = new FakeProfile(
                new FakeProperty("name", "value", ""),
                new FakeProperty("textures", "abcdef", "sig"));
        FakeItemStack item = new FakeItemStack();
        item.component("profile", profile);

        Settings.ItemGuardConfig twoProps = config(4, 100, 64, 1800, 256,
                2, 100, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(item, twoProps));

        Settings.ItemGuardConfig oneProp = config(4, 100, 64, 1800, 256,
                1, 100, 128, 65536);
        ItemStructureGuard.Violation props = ItemStructureGuard.validateItem(item, oneProp);
        assertNotNull(props);
        assertEquals("item-profile-properties", props.check());

        // name=4, value=5, signature=0; textures=8, value=6, signature=3 => 26 bytes.
        Settings.ItemGuardConfig enoughBytes = config(4, 100, 64, 1800, 256,
                2, 26, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(item, enoughBytes));
        Settings.ItemGuardConfig oneByteShort = config(4, 100, 64, 1800, 256,
                2, 25, 128, 65536);
        ItemStructureGuard.Violation bytes = ItemStructureGuard.validateItem(item, oneByteShort);
        assertNotNull(bytes);
        assertEquals("item-profile-bytes", bytes.check());

        // Native authlib Property is a record with name()/value()/signature()
        // accessors rather than getX() getters.
        FakeProfile nativeStyle = new FakeProfile(
                new NativeProperty("nm", "123456", ""));
        Settings.ItemGuardConfig nativeBytes = config(4, 100, 64, 1800, 256,
                2, 8, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(itemWith("profile", nativeStyle), nativeBytes));
        Settings.ItemGuardConfig nativeTooSmall = config(4, 100, 64, 1800, 256,
                2, 7, 128, 65536);
        ItemStructureGuard.Violation nativeViolation = ItemStructureGuard.validateItem(
                itemWith("profile", nativeStyle), nativeTooSmall);
        assertNotNull(nativeViolation);
        assertEquals("item-profile-bytes", nativeViolation.check());
    }

    @Test
    void cyclicOrUnreadableComponentGraphsAreRejectedAsMalformed() {
        FakeItemStack cyclic = new FakeItemStack();
        cyclic.component("self", cyclic);
        Settings.ItemGuardConfig config = config(8, 100, 64, 1800, 256,
                16, 8192, 128, 65536);
        ItemStructureGuard.Violation cycle = ItemStructureGuard.validateItem(cyclic, config);
        assertNotNull(cycle);
        assertEquals("item-malformed", cycle.check());

        FakeItemStack unreadable = new ThrowingItemStack();
        ItemStructureGuard.Violation malformed = ItemStructureGuard.validateItem(unreadable, config);
        assertNotNull(malformed);
        assertEquals("item-malformed", malformed.check());
    }

    @Test
    void disabledGuardIsANoOp() {
        FakeItemStack cyclic = new FakeItemStack();
        cyclic.component("self", cyclic);
        Settings.ItemGuardConfig disabled = new Settings.ItemGuardConfig(
                false, Settings.ItemDecodePolicy.STRUCTURAL, 4, 1458, 64, 1800,
                256, 16, 8192, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(cyclic, disabled));
    }

    @Test
    void nativeNbtAccessorShapeUsesSameDepthElementAndListBudgets() {
        CompoundTag root = new CompoundTag();
        CompoundTag child = new CompoundTag();
        root.put("child", child);
        Settings.ItemGuardConfig depthTwo = config(4, 100, 2, 1800, 256,
                16, 8192, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(itemWith("custom_data", root), depthTwo));
        CompoundTag grandchild = new CompoundTag();
        child.put("grandchild", grandchild);
        ItemStructureGuard.Violation depth = ItemStructureGuard.validateItem(
                itemWith("custom_data", root), depthTwo);
        assertNotNull(depth);
        assertEquals("item-nbt-depth", depth.check());

        CompoundTag leafRoot = new CompoundTag();
        leafRoot.put("a", new CompoundTag());
        Settings.ItemGuardConfig oneElement = config(4, 100, 64, 1, 256,
                16, 8192, 128, 65536);
        ItemStructureGuard.Violation elements = ItemStructureGuard.validateItem(
                itemWith("custom_data", leafRoot), oneElement);
        assertNotNull(elements);
        assertEquals("item-nbt-elements", elements.check());

        ListTag list = new ListTag();
        list.add(new ByteArrayTag(new byte[]{1}));
        list.add(new ByteArrayTag(new byte[]{2}));
        Settings.ItemGuardConfig listMaxTwo = config(4, 100, 64, 1800, 2,
                16, 8192, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(itemWith("custom_data", list), listMaxTwo));
        list.add(new ByteArrayTag(new byte[]{3}));
        ItemStructureGuard.Violation listViolation = ItemStructureGuard.validateItem(
                itemWith("custom_data", list), listMaxTwo);
        assertNotNull(listViolation);
        assertEquals("item-list-elements", listViolation.check());

        CompoundTag arrayRoot = new CompoundTag();
        arrayRoot.put("bytes", new ByteArrayTag(new byte[]{1, 2, 3}));
        ItemStructureGuard.Violation arrayViolation = ItemStructureGuard.validateItem(
                itemWith("custom_data", arrayRoot), listMaxTwo);
        assertNotNull(arrayViolation);
        assertEquals("item-list-elements", arrayViolation.check());
    }

    @Test
    void opaqueIterableComponentsAreNotWalkedAsCollections() {
        FakeItemStack one = new FakeItemStack();
        one.component("custom_name", new SelfIterableComponent());
        Settings.ItemGuardConfig oneComponent = config(4, 100, 64, 1800, 256,
                16, 8192, 1, 65536);
        assertNull(ItemStructureGuard.validateItem(one, oneComponent));

        // Chat components implement Iterable and yield themselves; they must
        // not be mistaken for cyclic item/NBT or walked into unrelated text.
        FakeItemStack two = new FakeItemStack();
        two.component("custom_name", new SelfIterableComponent());
        two.component("item_name", new SelfIterableComponent());
        ItemStructureGuard.Violation violation = ItemStructureGuard.validateItem(two, oneComponent);
        assertNotNull(violation);
        assertEquals("item-components", violation.check());
    }

    @Test
    void componentPatchMapFieldAndItemStackTemplateShapesAreSupported() {
        Map<Object, Object> patchMap = new LinkedHashMap<>();
        patchMap.put("nested", new ItemStackTemplate(new ItemStackTemplate(null)));
        FieldPatch patch = new FieldPatch(patchMap);
        FieldPatchItemStack root = new FieldPatchItemStack(patch);
        Settings.ItemGuardConfig twoLevels = config(2, 100, 64, 1800, 256,
                16, 8192, 128, 65536);
        ItemStructureGuard.Violation depth = ItemStructureGuard.validateItem(root, twoLevels);
        assertNotNull(depth);
        assertEquals("item-depth", depth.check());
        Settings.ItemGuardConfig depthThree = config(3, 100, 64, 1800, 256,
                16, 8192, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(root, depthThree));
    }

    @Test
    void conditionalPatchFieldIsReadAndProfilePartialGameProfileIsBounded() {
        FakeItemStack item = new FakeItemStack();
        item.component("profile", new ResolvableProfile(
                new FakeGameProfile(new FakeProperty("name", "123456", ""))));
        Settings.ItemGuardConfig bytes = config(4, 100, 64, 1800, 256,
                16, 10, 128, 65536);
        assertNull(ItemStructureGuard.validateItem(item, bytes));
        Settings.ItemGuardConfig tooSmall = config(4, 100, 64, 1800, 256,
                16, 9, 128, 65536);
        ItemStructureGuard.Violation violation = ItemStructureGuard.validateItem(item, tooSmall);
        assertNotNull(violation);
        assertEquals("item-profile-bytes", violation.check());
    }

    private static NBTCompound chain(int depth) {
        NBTCompound root = new NBTCompound();
        NBTCompound current = root;
        for (int i = 1; i < depth; i++) {
            NBTCompound child = new NBTCompound();
            current.setTag("child", child);
            current = child;
        }
        return root;
    }

    private static NBTCompound wrap(com.github.retrooper.packetevents.protocol.nbt.NBT value) {
        NBTCompound root = new NBTCompound();
        root.setTag("value", value);
        return root;
    }

    private static FakeItemStack itemWith(String key, Object value) {
        FakeItemStack item = new FakeItemStack();
        item.component(key, value);
        return item;
    }

    private static List<Object> list(Object... values) {
        return new ArrayList<>(List.of(values));
    }

    private static Settings.ItemGuardConfig config(
            int itemDepth,
            int items,
            int nbtDepth,
            int nbtElements,
            int listElements,
            int profileProperties,
            int profileBytes,
            int components,
            int packetBytes
    ) {
        return new Settings.ItemGuardConfig(
                true, Settings.ItemDecodePolicy.STRUCTURAL,
                itemDepth, items, nbtDepth, nbtElements, listElements,
                profileProperties, profileBytes, components, packetBytes);
    }

    private static class FakeItemStack {
        private final Map<Object, Optional<Object>> patch = new LinkedHashMap<>();
        private boolean empty;

        public boolean isEmpty() {
            return empty;
        }

        public Map<Object, Optional<Object>> getComponentsPatch() {
            return patch;
        }

        void component(String key, Object value) {
            patch.put(key, Optional.ofNullable(value));
        }
    }

    private record FakeProperty(String getName, String getValue, String getSignature) {
        // Accessors deliberately use the same getX shape as NMS/PacketEvents.
        public String name() {
            return getName;
        }
    }

    private record NativeProperty(String name, String value, String signature) {
    }

    private static final class SelfIterableComponent implements Iterable<Object> {
        @Override
        public java.util.Iterator<Object> iterator() {
            return List.<Object>of(this).iterator();
        }
    }

    private static final class FakeProfile {
        private final List<Object> properties;

        private FakeProfile(Object... properties) {
            this.properties = List.of(properties);
        }

        public List<Object> getProperties() {
            return properties;
        }
    }

    private static final class ThrowingItemStack extends FakeItemStack {
        @Override
        public Map<Object, Optional<Object>> getComponentsPatch() {
            throw new IllegalStateException("malformed");
        }
    }

    /** Mirrors 26.x BundleContents/ItemContainerContents elements. */
    private static final class ItemStackTemplate {
        private final ItemStackTemplate nested;

        private ItemStackTemplate(ItemStackTemplate nested) {
            this.nested = nested;
        }

        public Map<Object, Optional<Object>> components() {
            Map<Object, Optional<Object>> map = new LinkedHashMap<>();
            if (nested != null) {
                map.put("container", Optional.of(nested));
            }
            return map;
        }
    }

    /** Patch object without entrySet(), exposing its map field like 26.x. */
    private static final class FieldPatch {
        private final Map<Object, Object> map;

        private FieldPatch(Map<Object, Object> map) {
            this.map = map;
        }
    }

    private static final class FieldPatchItemStack {
        private final FieldPatch patch;

        private FieldPatchItemStack(FieldPatch patch) {
            this.patch = patch;
        }

        public boolean isEmpty() {
            return false;
        }

        public FieldPatch getComponentsPatch() {
            return patch;
        }
    }

    private static final class ResolvableProfile {
        private final FakeGameProfile partial;

        private ResolvableProfile(FakeGameProfile partial) {
            this.partial = partial;
        }

        public FakeGameProfile partialProfile() {
            return partial;
        }
    }

    private static final class FakeGameProfile {
        private final List<Object> properties;

        private FakeGameProfile(Object... properties) {
            this.properties = List.of(properties);
        }

        public List<Object> getProperties() {
            return properties;
        }
    }
}
