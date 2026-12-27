package dev.aegisps.guard;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Persistent IP blocklist. Writes are coalesced through a dirty flag and an
 * atomic temp-file replace, so auto-block bursts never rewrite YAML per event.
 */
public final class IpBlockStore {
    private final File file;
    private final Logger logger;
    private final ConcurrentHashMap<String, BlockEntry> blocks = new ConcurrentHashMap<>();
    private final AtomicBoolean dirty = new AtomicBoolean();

    public IpBlockStore(File file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    public void load() {
        blocks.clear();
        dirty.set(false);
        if (!file.isFile()) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(reader);
            List<Map<?, ?>> rawList = yaml.getMapList("blocked");
            int skipped = 0;
            for (Map<?, ?> raw : rawList) {
                Object ipValue = raw.get("ip");
                if (!(ipValue instanceof String ip) || ip.isBlank()) {
                    skipped++;
                    continue;
                }
                long expiresAt = toLong(raw.get("expires-at"));
                long createdAt = toLong(raw.get("created-at"));
                String reason = raw.get("reason") instanceof String text ? text : "Not specified";
                blocks.put(ip, new BlockEntry(ip, expiresAt, reason, createdAt));
            }
            long now = System.currentTimeMillis();
            boolean removed = blocks.values().removeIf(entry -> entry.isExpired(now));
            if (removed) {
                dirty.set(true);
            }
            if (skipped > 0) {
                logger.warning("AegisPacketShield: skipped malformed entries in blocked-ips.yml: " + skipped);
            }
        } catch (IOException | RuntimeException e) {
            logger.log(Level.WARNING, "AegisPacketShield: failed to read blocked-ips.yml; the IP blocklist will start empty", e);
            blocks.clear();
        }
    }

    private static long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ignored) {
                return 0L;
            }
        }
        return 0L;
    }

    public boolean isBlocked(String ipKey, long nowMillis) {
        BlockEntry entry = blocks.get(ipKey);
        if (entry == null) {
            return false;
        }
        if (entry.isExpired(nowMillis)) {
            if (blocks.remove(ipKey, entry)) {
                dirty.set(true);
            }
            return false;
        }
        return true;
    }

    public BlockEntry get(String ipKey, long nowMillis) {
        BlockEntry entry = blocks.get(ipKey);
        if (entry == null) {
            return null;
        }
        if (entry.isExpired(nowMillis)) {
            if (blocks.remove(ipKey, entry)) {
                dirty.set(true);
            }
            return null;
        }
        return entry;
    }

    /**
     * Adds or replaces a block.
     *
     * @return true when the key was not actively blocked before this call
     */
    public boolean block(String ipKey, long expiresAtMillis, String reason, long nowMillis) {
        BlockEntry previous = blocks.put(ipKey, new BlockEntry(ipKey, expiresAtMillis, reason, nowMillis));
        dirty.set(true);
        return previous == null || previous.isExpired(nowMillis);
    }

    public boolean unblock(String ipKey) {
        BlockEntry removed = blocks.remove(ipKey);
        if (removed != null) {
            dirty.set(true);
            return true;
        }
        return false;
    }

    public List<BlockEntry> list(long nowMillis) {
        prune(nowMillis);
        List<BlockEntry> result = new ArrayList<>();
        for (BlockEntry entry : blocks.values()) {
            if (!entry.isExpired(nowMillis)) {
                result.add(entry);
            }
        }
        result.sort(Comparator.comparingLong(BlockEntry::createdAtMillis).thenComparing(BlockEntry::ip));
        return result;
    }

    public int count(long nowMillis) {
        prune(nowMillis);
        return blocks.size();
    }

    public void prune(long nowMillis) {
        if (blocks.values().removeIf(entry -> entry.isExpired(nowMillis))) {
            dirty.set(true);
        }
    }

    public void saveIfDirty() {
        if (!dirty.getAndSet(false)) {
            return;
        }
        try {
            writeSnapshot();
        } catch (IOException | RuntimeException e) {
            dirty.set(true);
            logger.log(Level.WARNING, "AegisPacketShield: failed to save blocked-ips.yml", e);
        }
    }

    private synchronized void writeSnapshot() throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("Cannot create directory " + parent);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().setHeader(List.of(
                "AegisPacketShield: persistent and temporary IP blocks.",
                "This file is managed by the plugin; manual edits are allowed while the server is stopped.",
                "expires-at is a Unix timestamp in milliseconds; 0 means a permanent block."
        ));
        List<Map<String, Object>> serialized = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (BlockEntry entry : blocks.values()) {
            if (entry.isExpired(now)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("ip", entry.ip());
            item.put("expires-at", entry.expiresAtMillis());
            item.put("created-at", entry.createdAtMillis());
            item.put("reason", entry.reason());
            serialized.add(item);
        }
        yaml.set("blocked", serialized);
        Path target = file.toPath();
        Path temp = target.resolveSibling(file.getName() + ".tmp");
        yaml.save(temp.toFile());
        try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public record BlockEntry(String ip, long expiresAtMillis, String reason, long createdAtMillis) {
        public boolean permanent() {
            return expiresAtMillis <= 0L;
        }

        public boolean isExpired(long nowMillis) {
            return !permanent() && expiresAtMillis <= nowMillis;
        }
    }
}
