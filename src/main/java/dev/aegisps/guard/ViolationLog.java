package dev.aegisps.guard;

import dev.aegisps.api.ViolationRecord;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Bounded, thread-safe, newest-last ring buffer of content-free violations. */
public final class ViolationLog {
    public static final int DEFAULT_CAPACITY = 256;

    private final ArrayDeque<ViolationRecord> entries;
    private final int capacity;

    public ViolationLog(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be positive");
        }
        this.capacity = capacity;
        this.entries = new ArrayDeque<>(capacity);
    }

    public synchronized void add(ViolationRecord record) {
        if (record == null) {
            return;
        }
        if (entries.size() >= capacity) {
            entries.removeFirst();
        }
        entries.addLast(record);
    }

    /** Returns up to {@code limit} records, newest first. */
    public synchronized List<ViolationRecord> recent(int limit) {
        if (limit <= 0 || entries.isEmpty()) {
            return List.of();
        }
        int count = Math.min(limit, entries.size());
        List<ViolationRecord> result = new ArrayList<>(count);
        Iterator<ViolationRecord> iterator = entries.descendingIterator();
        while (count > 0 && iterator.hasNext()) {
            result.add(iterator.next());
            count--;
        }
        return List.copyOf(result);
    }

    public synchronized int size() {
        return entries.size();
    }
}
