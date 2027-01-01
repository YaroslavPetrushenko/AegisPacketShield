package dev.aegisps.guard;

import dev.aegisps.config.Settings;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Recursive, budgeted inspection of decoded item stacks, their component
 * patches, nested items and NBT. The guard is reflection based so it works
 * against Mojang-mapped Paper/Folia and PacketEvents item objects without
 * linking server internals. It never mutates a packet.
 *
 * <p>Decoded packets are already bounded by the pre-decode raw byte budget.
 * This guard adds structural limits on item depth, item count, component
 * patches, NBT depth/elements, list/array sizes and profile properties.</p>
 */
public final class ItemStructureGuard {
    private static final Object MISSING = new Object();
    private static final int MAX_DETAIL_DEPTH = 8;
    private static final Map<MethodKey, Optional<Method>> METHODS = new ConcurrentHashMap<>();
    private static final Map<FieldKey, Optional<Field>> FIELDS = new ConcurrentHashMap<>();

    private ItemStructureGuard() {
    }

    public record Violation(String check, String detail) {
    }

    /** Inspects a packet's top-level item stacks. */
    public static Violation validate(Collection<?> roots, Settings.ItemGuardConfig config) {
        if (config == null || !config.enabled()) {
            return null;
        }
        Inspector inspector = new Inspector(config);
        try {
            if (roots != null) {
                for (Object root : roots) {
                    inspector.inspectItem(root, 1);
                }
            }
            return null;
        } catch (Stop stop) {
            return stop.violation;
        } catch (RuntimeException malformed) {
            // A structural guard must not fail open if a component object is
            // malformed or cannot be traversed safely.
            return new Violation("item-malformed", "unreadable item/NBT structure");
        }
    }

    /** Convenience overload for a single top-level item. */
    public static Violation validateItem(Object item, Settings.ItemGuardConfig config) {
        return validate(item == null ? List.of() : List.of(item), config);
    }

    private static final class Stop extends RuntimeException {
        private final Violation violation;

        private Stop(Violation violation) {
            super(null, null, false, false);
            this.violation = violation;
        }
    }

    private static final class Inspector {
        private final Settings.ItemGuardConfig config;
        private final IdentityHashMap<Object, Boolean> visited = new IdentityHashMap<>();
        private int items;
        private int nbtElements;

        private Inspector(Settings.ItemGuardConfig config) {
            this.config = config;
        }

        private void fail(String check, String detail) {
            throw new Stop(new Violation(check, detail));
        }

        private void enter(Object value) {
            if (value == null || isScalar(value)) {
                return;
            }
            if (visited.put(value, Boolean.TRUE) != null) {
                fail("item-malformed", "cyclic item/NBT structure");
            }
        }

        private void inspectItem(Object raw, int depth) {
            Object item = unwrapOptional(raw);
            if (item == null) {
                return;
            }
            if (!isItemStack(item)) {
                inspectComponentValue(item, depth, "component");
                return;
            }
            if (isEmptyItem(item)) {
                return;
            }
            enter(item);
            if (depth > config.maxItemDepth()) {
                fail("item-depth", "item depth " + depth + " > " + config.maxItemDepth());
            }
            items++;
            if (items > config.maxItemsPerPacket()) {
                fail("item-count", "items " + items + " > " + config.maxItemsPerPacket());
            }

            Object patches = componentPatch(item);
            if (patches == MISSING || patches == null) {
                return;
            }
            int components = 0;
            for (Map.Entry<?, ?> entry : entries(patches)) {
                Object value = unwrapOptional(entry.getValue());
                if (value == null) {
                    continue;
                }
                components++;
                if (components > config.maxComponentsPerItem()) {
                    fail("item-components", "components " + components + " > "
                            + config.maxComponentsPerItem());
                }
                inspectComponentValue(value, depth, componentName(entry.getKey()));
            }
        }

        private Object componentPatch(Object item) {
            Object patches = tryCall(item, "getComponentsPatch", "componentsPatch");
            if (patches != MISSING && patches != null) {
                return patches;
            }
            if ("ItemStackTemplate".equals(item.getClass().getSimpleName())) {
                // 1.21.11+/26.x container components hold immutable stack
                // templates with a components() patch rather than ItemStack.
                Object template = tryCall(item, "components");
                if (template != MISSING && template != null) {
                    return template;
                }
            }
            Object components = tryCall(item, "getComponents", "components");
            if (components == MISSING || components == null) {
                return MISSING;
            }
            Object map = tryCall(components, "getPatches", "patches");
            return map != MISSING ? map : components;
        }

        private void inspectComponentValue(Object raw, int itemDepth, String componentName) {
            Object value = unwrapOptional(raw);
            if (value == null) {
                return;
            }
            if (isItemStack(value)) {
                inspectItem(value, itemDepth + 1);
                return;
            }
            if (isNbt(value)) {
                inspectNbt(value, 1);
                return;
            }
            if (isProfile(value)) {
                inspectProfile(value);
                return;
            }
            // CustomData and similar wrappers expose their NBT payload through
            // a safe getter. Only recurse when the result is recognisably NBT.
            Object tag = tryCall(value, "getUnsafe", "getTag", "getCompoundTag", "tag");
            if (tag != MISSING && tag != null && isNbt(tag)) {
                inspectNbt(tag, 1);
                return;
            }
            if (inspectItemCollection(value, itemDepth)) {
                return;
            }
            Object pages = tryCall(value, "pages", "getPages");
            if (pages != MISSING && pages != null) {
                inspectCollection(pages, itemDepth, componentName, true);
                return;
            }
            if (value instanceof Optional<?> optional) {
                if (optional.isPresent()) {
                    inspectComponentValue(optional.get(), itemDepth, componentName);
                }
                return;
            }
            if (value instanceof Map<?, ?> map) {
                checkListSize(map.size(), componentName + " map");
                enter(value);
                for (Object entryObject : map.entrySet()) {
                    Map.Entry<?, ?> entry = (Map.Entry<?, ?>) entryObject;
                    inspectComponentValue(entry.getKey(), itemDepth, componentName + " key");
                    inspectComponentValue(entry.getValue(), itemDepth, componentName + " value");
                }
                return;
            }
            if (value instanceof Collection<?> collection) {
                inspectCollection(collection, itemDepth, componentName, false);
                return;
            }
            if (value.getClass().isArray()) {
                inspectCollection(value, itemDepth, componentName, false);
            }
        }

        private boolean inspectItemCollection(Object value, int itemDepth) {
            Object items = tryCall(value, "getItems", "items");
            if (items == MISSING) {
                // NMS ItemContainerContents exposes its NonNullList only as a
                // field in 1.21.1; 26.x may expose a getter.
                if ("ItemContainerContents".equals(value.getClass().getSimpleName())) {
                    items = tryField(value, "items");
                }
            }
            if (items == MISSING || items == null) {
                return false;
            }
            if (!(items instanceof Iterable<?>) && !items.getClass().isArray()
                    && !(items instanceof Map<?, ?>)) {
                return false;
            }
            inspectCollection(items, itemDepth, "component items", false);
            return true;
        }

        private void inspectCollection(Object collection, int itemDepth,
                                       String componentName, boolean pages) {
            if (collection instanceof Map<?, ?> map) {
                inspectListElements(map.size(), componentName + " map");
                enter(map);
                for (Object value : map.values()) {
                    inspectComponentValue(value, itemDepth, componentName);
                }
                return;
            }
            enter(collection);
            if (collection.getClass().isArray()) {
                int length = Array.getLength(collection);
                inspectListElements(length, componentName + " array");
                Class<?> componentType = collection.getClass().getComponentType();
                if (componentType.isPrimitive()) {
                    return;
                }
                for (int i = 0; i < length; i++) {
                    Object element = Array.get(collection, i);
                    if (pages) {
                        inspectPage(element);
                    } else {
                        inspectComponentValue(element, itemDepth, componentName);
                    }
                }
                return;
            }
            if (collection instanceof Iterable<?> iterable) {
                int index = 0;
                for (Object element : iterable) {
                    index++;
                    inspectListElements(index, componentName + " list");
                    if (pages) {
                        inspectPage(element);
                    } else {
                        inspectComponentValue(element, itemDepth, componentName);
                    }
                }
            }
        }

        private void inspectPage(Object page) {
            Object value = unwrapOptional(page);
            if (value == null) {
                return;
            }
            if (value instanceof String string) {
                return;
            }
            inspectComponentValue(value, 1, "page");
        }

        private void inspectProfile(Object profile) {
            enter(profile);
            Object properties = tryCall(profile, "getProperties", "properties");
            if (properties == MISSING || properties == null) {
                // 26.x ResolvableProfile is abstract and exposes its partial
                // GameProfile (and PropertyMap) through partialProfile().
                Object nested = tryCall(profile, "partialProfile", "gameProfile", "getProfile");
                if (nested != MISSING && nested != null && nested != profile) {
                    properties = tryCall(nested, "getProperties", "properties");
                }
            }
            if (properties == MISSING || properties == null) {
                properties = tryCall(profile, "propertiesMap");
            }
            if (properties == MISSING || properties == null) {
                checkProfile(0, 0);
                return;
            }
            if (properties instanceof Map<?, ?> map) {
                checkProfile(map.size(), profileBytes(map.values()));
                return;
            }
            if (properties instanceof Iterable<?> iterable) {
                int count = 0;
                long bytes = 0;
                for (Object element : iterable) {
                    count++;
                    bytes += propertyBytes(element);
                    // Early fail prevents scanning an enormous profile list.
                    if (count > config.maxProfileProperties()) {
                        fail("item-profile-properties",
                                "profile properties " + count + " > " + config.maxProfileProperties());
                    }
                    if (bytes > config.maxProfileBytes()) {
                        fail("item-profile-bytes",
                                "profile bytes " + bytes + " > " + config.maxProfileBytes());
                    }
                }
                checkProfile(count, bytes);
                return;
            }
            Object entries = tryCall(properties, "entries");
            if (entries != MISSING && entries instanceof Iterable<?> iterable) {
                int count = 0;
                long bytes = 0;
                for (Object element : iterable) {
                    count++;
                    bytes += propertyBytes(element);
                    if (count > config.maxProfileProperties()) {
                        fail("item-profile-properties",
                                "profile properties " + count + " > " + config.maxProfileProperties());
                    }
                    if (bytes > config.maxProfileBytes()) {
                        fail("item-profile-bytes",
                                "profile bytes " + bytes + " > " + config.maxProfileBytes());
                    }
                }
                checkProfile(count, bytes);
            }
        }

        private void checkProfile(int count, long bytes) {
            if (count > config.maxProfileProperties()) {
                fail("item-profile-properties",
                        "profile properties " + count + " > " + config.maxProfileProperties());
            }
            if (bytes > config.maxProfileBytes()) {
                fail("item-profile-bytes",
                        "profile bytes " + bytes + " > " + config.maxProfileBytes());
            }
        }

        private long profileBytes(Collection<?> values) {
            long bytes = 0;
            for (Object value : values) {
                bytes += propertyBytes(value);
                if (bytes > config.maxProfileBytes()) {
                    fail("item-profile-bytes",
                            "profile bytes " + bytes + " > " + config.maxProfileBytes());
                }
            }
            return bytes;
        }

        private long propertyBytes(Object property) {
            Object target = property;
            if (property instanceof Map.Entry<?, ?> entry) {
                target = entry.getValue();
            }
            if (target == null) {
                return 0;
            }
            if (target instanceof String string) {
                return utf8Bytes(string);
            }
            long bytes = 0;
            for (String[] names : new String[][]{
                    {"getName", "name"},
                    {"getValue", "value"},
                    {"getSignature", "signature"}
            }) {
                Object part = tryCall(target, names);
                if (part == MISSING || part == null) {
                    continue;
                }
                if (part instanceof CharSequence text) {
                    bytes += utf8Bytes(text.toString());
                }
            }
            return bytes;
        }

        private void inspectNbt(Object raw, int depth) {
            Object tag = unwrapOptional(raw);
            if (tag == null) {
                return;
            }
            enter(tag);
            if (depth > config.maxNbtDepth()) {
                fail("item-nbt-depth",
                        "NBT depth " + depth + " > " + config.maxNbtDepth());
            }
            nbtElements++;
            if (nbtElements > config.maxNbtElementsPerPacket()) {
                fail("item-nbt-elements", "NBT elements " + nbtElements + " > "
                        + config.maxNbtElementsPerPacket());
            }
            String simple = tag.getClass().getSimpleName();
            if ("CompoundTag".equals(simple) || "NBTCompound".equals(simple)) {
                Object tags = tryCall(tag, "getTags");
                if (tags instanceof Map<?, ?> map) {
                    for (Object value : map.values()) {
                        inspectNbt(value, depth + 1);
                    }
                    return;
                }
                Object keys = tryCall(tag, "getAllKeys");
                if (keys instanceof Iterable<?> iterable) {
                    for (Object key : iterable) {
                        if (!(key instanceof String name)) {
                            continue;
                        }
                        Object value = tryCallWith(tag, "get", name);
                        if (value != MISSING) {
                            inspectNbt(value, depth + 1);
                        }
                    }
                }
                return;
            }
            if ("ListTag".equals(simple) || "NBTList".equals(simple)) {
                Object tags = tryCall(tag, "getTags");
                if (tags instanceof List<?> list) {
                    inspectListElements(list.size(), "NBT list");
                    for (Object value : list) {
                        inspectNbt(value, depth + 1);
                    }
                    return;
                }
                Object sizeObject = tryCall(tag, "size");
                if (sizeObject instanceof Number number) {
                    int size = number.intValue();
                    inspectListElements(size, "NBT list");
                    for (int i = 0; i < size; i++) {
                        Object value = tryCallWith(tag, "getTag", i);
                        if (value == MISSING) {
                            value = tryCallWith(tag, "get", i);
                        }
                        if (value != MISSING) {
                            inspectNbt(value, depth + 1);
                        }
                    }
                }
                return;
            }
            if ("ByteArrayTag".equals(simple) || "IntArrayTag".equals(simple)
                    || "LongArrayTag".equals(simple)) {
                inspectListElements(arrayLength(tag), "NBT array");
                return;
            }
            if ("NBTByteArray".equals(simple) || "NBTIntArray".equals(simple)
                    || "NBTLongArray".equals(simple)) {
                Object array = tryCall(tag, "getValue");
                if (array != null && array != MISSING && array.getClass().isArray()) {
                    inspectListElements(Array.getLength(array), "NBT array");
                }
            }
        }

        private int arrayLength(Object tag) {
            Object array = tryCall(tag, "getAsByteArray", "getAsIntArray", "getAsLongArray");
            if (array == MISSING || array == null || !array.getClass().isArray()) {
                return 0;
            }
            return Array.getLength(array);
        }

        private void inspectListElements(int size, String what) {
            if (size > config.maxListArrayElements()) {
                fail("item-list-elements", what + " entries " + size + " > "
                        + config.maxListArrayElements());
            }
        }

        private void checkListSize(int size, String what) {
            inspectListElements(size, what);
        }

        private static long utf8Bytes(String value) {
            return value == null ? 0L : value.getBytes(StandardCharsets.UTF_8).length;
        }

        private String componentName(Object key) {
            if (key == null) {
                return "component";
            }
            Object name = tryCall(key, "getName", "name");
            if (name != MISSING && name != null) {
                String text = name.toString();
                if (text.length() > 80) {
                    text = text.substring(0, 80);
                }
                return text;
            }
            String text = key.toString();
            return text.length() > 80 ? text.substring(0, 80) : text;
        }
    }

    private static Object unwrapOptional(Object value) {
        if (value instanceof Optional<?> optional) {
            return optional.isPresent() ? optional.get() : null;
        }
        return value;
    }

    private static boolean isScalar(Object value) {
        return value instanceof String || value instanceof Number || value instanceof Boolean
                || value instanceof Character || value instanceof Enum<?>;
    }

    private static boolean isEmptyItem(Object item) {
        Object empty = tryCall(item, "isEmpty");
        return empty instanceof Boolean flag && flag;
    }

    private static boolean isItemStack(Object value) {
        if (value == null) {
            return false;
        }
        String simple = value.getClass().getSimpleName();
        return simple.equals("ItemStack") || simple.endsWith("ItemStack")
                || simple.equals("ItemStackTemplate");
    }

    private static boolean isNbt(Object value) {
        if (value == null) {
            return false;
        }
        String name = value.getClass().getName();
        if (name.startsWith("net.minecraft.nbt.")) {
            return name.endsWith("Tag");
        }
        if (name.startsWith("com.github.retrooper.packetevents.protocol.nbt.")
                && value.getClass().getSimpleName().startsWith("NBT")) {
            return !name.contains(".serializer.") && !name.contains(".codec.");
        }
        return false;
    }

    private static boolean isProfile(Object value) {
        if (value == null) {
            return false;
        }
        String simple = value.getClass().getSimpleName();
        if (simple.equals("ItemProfile") || simple.equals("ResolvableProfile")
                || simple.equals("FakeProfile")) {
            return true;
        }
        return simple.endsWith("Profile") && value.getClass().getName().contains(".component.");
    }

    private static List<Map.Entry<?, ?>> entries(Object patches) {
        List<Map.Entry<?, ?>> result = new ArrayList<>();
        if (patches instanceof Map<?, ?> map) {
            result.addAll(map.entrySet());
            return result;
        }
        Object entrySet = tryCall(patches, "entrySet");
        if (entrySet instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                if (item instanceof Map.Entry<?, ?> entry) {
                    result.add(entry);
                }
            }
            return result;
        }
        // 26.x DataComponentPatch exposes no entrySet(); its public map field
        // stores DataComponentType -> value (or Optional for removals).
        Object map = tryField(patches, "map");
        if (map instanceof Map<?, ?> fieldMap) {
            result.addAll(fieldMap.entrySet());
            return result;
        }
        if (patches instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                if (item instanceof Map.Entry<?, ?> entry) {
                    result.add(entry);
                }
            }
        }
        return result;
    }

    private static Object tryCall(Object target, String... names) {
        if (target == null) {
            return MISSING;
        }
        for (String name : names) {
            Optional<Method> method = method(target.getClass(), name);
            if (method.isEmpty()) {
                continue;
            }
            try {
                return method.get().invoke(target);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Item guard cannot read "
                        + target.getClass().getName() + "#" + name, e);
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause();
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                if (cause instanceof Error error) {
                    throw error;
                }
                throw new IllegalStateException("Item guard getter failed for "
                        + target.getClass().getName() + "#" + name, cause);
            }
        }
        return MISSING;
    }

    private static Object tryCallWith(Object target, String name, Object argument) {
        if (target == null) {
            return MISSING;
        }
        Optional<Method> method = method(target.getClass(), name, argument);
        if (method.isEmpty()) {
            return MISSING;
        }
        try {
            return method.get().invoke(target, argument);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Item guard cannot read "
                    + target.getClass().getName() + "#" + name, e);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Item guard method failed for "
                    + target.getClass().getName() + "#" + name, cause);
        }
    }

    private static Optional<Method> method(Class<?> type, String name) {
        return METHODS.computeIfAbsent(new MethodKey(type, name, null, null), key -> {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                try {
                    Method found = current.getDeclaredMethod(name);
                    found.setAccessible(true);
                    return Optional.of(found);
                } catch (NoSuchMethodException ignored) {
                    // continue
                }
            }
            return Optional.empty();
        });
    }

    private static Optional<Method> method(Class<?> type, String name, Object argument) {
        Class<?> argumentType = argument == null ? Object.class : argument.getClass();
        return METHODS.computeIfAbsent(new MethodKey(type, name, argumentType, null), key -> {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                for (Method candidate : current.getDeclaredMethods()) {
                    if (!candidate.getName().equals(name) || candidate.getParameterCount() != 1) {
                        continue;
                    }
                    Class<?> parameter = candidate.getParameterTypes()[0];
                    if (parameter.isAssignableFrom(argumentType)
                            || (parameter == int.class && argumentType == Integer.class)) {
                        candidate.setAccessible(true);
                        return Optional.of(candidate);
                    }
                }
            }
            return Optional.empty();
        });
    }

    private static Object tryField(Object target, String name) {
        if (target == null) {
            return MISSING;
        }
        Optional<Field> field = FIELDS.computeIfAbsent(new FieldKey(target.getClass(), name), key -> {
            for (Class<?> current = key.type(); current != null; current = current.getSuperclass()) {
                try {
                    Field found = current.getDeclaredField(name);
                    found.setAccessible(true);
                    return Optional.of(found);
                } catch (NoSuchFieldException ignored) {
                    // continue
                }
            }
            return Optional.empty();
        });
        if (field.isEmpty()) {
            return MISSING;
        }
        try {
            return field.get().get(target);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Item guard cannot read field "
                    + target.getClass().getName() + "#" + name, e);
        }
    }

    private record MethodKey(Class<?> type, String name, Class<?> argumentType, Object unused) {
    }

    private record FieldKey(Class<?> type, String name) {
    }
}
