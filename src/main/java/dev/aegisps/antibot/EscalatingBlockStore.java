package dev.aegisps.antibot;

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
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Persistent storage for escalating auto-block strike history. The file is
 * written atomically during maintenance and shutdown, never from a Netty
 * packet thread. Invalid or stale entries are ignored on load.
 */
public final class EscalatingBlockStore {
    private final File file;
    private final Logger logger;

    public EscalatingBlockStore(File file, Logger logger) {
        this.file = Objects.requireNonNull(file, "file");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /** Loads raw entries; the policy validates expiry against its current memory window. */
    public Map<String, SavedStrike> load() {
        if (!file.isFile()) {
            return Map.of();
        }
        Map<String, SavedStrike> result = new LinkedHashMap<>();
        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(reader);
            int skipped = 0;
            for (Map<?, ?> raw : yaml.getMapList("strikes")) {
                Object ipValue = raw.get("ip");
                long strikes = toLong(raw.get("strikes"), -1L);
                long lastOffense = toLong(raw.get("last-offense-at"), -1L);
                if (!(ipValue instanceof String ip) || ip.isBlank()
                        || strikes < 1L || strikes > Integer.MAX_VALUE || lastOffense <= 0L) {
                    skipped++;
                    continue;
                }
                result.put(ip, new SavedStrike(ip, (int) strikes, lastOffense));
            }
            if (skipped > 0) {
                logger.warning("AegisPacketShield: skipped malformed entries in block-strikes.yml: " + skipped);
            }
        } catch (IOException | RuntimeException e) {
            logger.log(Level.WARNING,
                    "AegisPacketShield: failed to read block-strikes.yml; escalating strike history will start empty",
                    e);
            return Map.of();
        }
        return result;
    }

    /**
     * Writes a snapshot atomically.
     *
     * @return true on success; on failure the caller keeps its dirty flag set
     */
    public boolean save(Collection<SavedStrike> strikes) {
        List<SavedStrike> ordered = new ArrayList<>(Objects.requireNonNull(strikes, "strikes"));
        ordered.sort(Comparator.comparingLong(SavedStrike::lastOffenseMillis).reversed()
                .thenComparing(SavedStrike::ipKey));
        try {
            writeSnapshot(ordered);
            return true;
        } catch (IOException | RuntimeException e) {
            logger.log(Level.WARNING, "AegisPacketShield: failed to save block-strikes.yml", e);
            return false;
        }
    }

    private synchronized void writeSnapshot(List<SavedStrike> strikes) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("Cannot create directory " + parent);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().setHeader(List.of(
                "AegisPacketShield: escalating auto-block strike history.",
                "This file is managed by the plugin; manual edits are allowed while the server is stopped.",
                "last-offense-at is a Unix timestamp in milliseconds."
        ));
        List<Map<String, Object>> serialized = new ArrayList<>();
        for (SavedStrike strike : strikes) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("ip", strike.ipKey());
            item.put("strikes", strike.strikes());
            item.put("last-offense-at", strike.lastOffenseMillis());
            serialized.add(item);
        }
        yaml.set("strikes", serialized);
        Path target = file.toPath();
        Path temp = target.resolveSibling(file.getName() + ".tmp");
        try {
            yaml.save(temp.toFile());
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
                // Keep the original failure as the diagnostic.
            }
            throw e;
        }
    }

    private static long toLong(Object value, long fallback) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    public record SavedStrike(String ipKey, int strikes, long lastOffenseMillis) {
    }
}
