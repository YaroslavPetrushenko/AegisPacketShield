package net.minecraft.nbt;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Test-only stand-in for the decoded NMS CompoundTag accessor shape. */
public final class CompoundTag {
    private final Map<String, Object> tags = new LinkedHashMap<>();

    public CompoundTag put(String key, Object value) {
        tags.put(key, value);
        return this;
    }

    public Set<String> getAllKeys() {
        return tags.keySet();
    }

    public Object get(String key) {
        return tags.get(key);
    }
}
