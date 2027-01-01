package net.minecraft.nbt;

import java.util.ArrayList;
import java.util.List;

/** Test-only stand-in for the decoded NMS ListTag accessor shape. */
public final class ListTag {
    private final List<Object> values = new ArrayList<>();

    public ListTag add(Object value) {
        values.add(value);
        return this;
    }

    public int size() {
        return values.size();
    }

    public Object get(int index) {
        return values.get(index);
    }
}
