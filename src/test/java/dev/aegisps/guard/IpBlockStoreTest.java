package dev.aegisps.guard;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IpBlockStoreTest {
    @Test
    void automaticBlockCapEvictsOldestAndPersistsFlags(@TempDir Path tempDir) {
        File file = tempDir.resolve("blocked-ips.yml").toFile();
        Logger logger = Logger.getLogger("aegis-blockstore-test");
        IpBlockStore store = new IpBlockStore(file, logger);
        long now = System.currentTimeMillis();
        store.block("203.0.113.9", 0L, "manual permanent", now);
        for (int i = 0; i < 150; i++) {
            store.block("198.51.100." + i, now + 60_000L, "connection limit exceeded", now + i, true);
        }
        store.enforceAutomaticLimit(100, now + 149L);

        List<IpBlockStore.BlockEntry> entries = store.list(now + 149L);
        long automatic = entries.stream().filter(IpBlockStore.BlockEntry::automatic).count();
        assertEquals(90L, automatic, "automatic blocks must trim down to ~90% of the cap");
        IpBlockStore.BlockEntry manual = entries.stream()
                .filter(entry -> entry.ip().equals("203.0.113.9")).findFirst().orElse(null);
        assertNotNull(manual, "manual blocks must never be evicted by the automatic cap");
        assertFalse(manual.automatic());
        assertNull(entries.stream().filter(entry -> entry.ip().equals("198.51.100.0")).findFirst().orElse(null));
        assertNotNull(entries.stream().filter(entry -> entry.ip().equals("198.51.100.149")).findFirst().orElse(null));
        IpBlockStore.Stats stats = store.stats(now + 149L);
        assertEquals(91, stats.activeEntries());
        assertEquals(90, stats.automaticEntries());
        assertEquals(1, stats.manualEntries());
        assertEquals(60L, stats.automaticEvictions());

        store.saveIfDirty();
        IpBlockStore reloaded = new IpBlockStore(file, logger);
        reloaded.load();
        List<IpBlockStore.BlockEntry> afterReload = reloaded.list(now + 149L);
        assertEquals(91, afterReload.size());
        assertEquals(90L, afterReload.stream().filter(IpBlockStore.BlockEntry::automatic).count());
        assertTrue(afterReload.stream().anyMatch(entry -> entry.ip().equals("203.0.113.9") && !entry.automatic()));
        assertTrue(afterReload.stream().anyMatch(entry -> entry.ip().equals("198.51.100.149") && entry.automatic()));
        IpBlockStore.Stats reloadedStats = reloaded.stats(now + 149L);
        assertEquals(91, reloadedStats.activeEntries());
        assertEquals(90, reloadedStats.automaticEntries());
        assertEquals(1, reloadedStats.manualEntries());
        assertEquals(0L, reloadedStats.automaticEvictions(), "eviction counter is per runtime load");
    }

    @Test
    void legacyAutoBlockReasonsAreInferredOnLoad(@TempDir Path tempDir) throws Exception {
        File file = tempDir.resolve("blocked-ips.yml").toFile();
        Files.writeString(file.toPath(), """
                blocked:
                - ip: '203.0.113.1'
                  expires-at: 0
                  created-at: 1000
                  reason: connection limit exceeded
                - ip: '203.0.113.2'
                  expires-at: 0
                  created-at: 1000
                  reason: 'packet exploit: rename-item-length'
                - ip: '203.0.113.3'
                  expires-at: 0
                  created-at: 1000
                  reason: manual reason
                """);
        IpBlockStore store = new IpBlockStore(file, Logger.getLogger("aegis-blockstore-test"));
        store.load();
        List<IpBlockStore.BlockEntry> entries = store.list(2_000L);
        assertEquals(3, entries.size());
        assertTrue(entries.stream().anyMatch(entry -> entry.ip().equals("203.0.113.1") && entry.automatic()));
        assertTrue(entries.stream().anyMatch(entry -> entry.ip().equals("203.0.113.2") && entry.automatic()));
        assertTrue(entries.stream().anyMatch(entry -> entry.ip().equals("203.0.113.3") && !entry.automatic()));
        IpBlockStore.Stats stats = store.stats(2_000L);
        assertEquals(3, stats.activeEntries());
        assertEquals(2, stats.automaticEntries());
        assertEquals(1, stats.manualEntries());
        assertEquals(0L, stats.automaticEvictions());
    }
}
