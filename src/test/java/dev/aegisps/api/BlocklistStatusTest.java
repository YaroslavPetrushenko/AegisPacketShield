package dev.aegisps.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BlocklistStatusTest {
    @Test
    void validatesCountersAndProvidesInactiveSnapshot() {
        BlocklistStatus inactive = BlocklistStatus.inactive();
        assertEquals(0, inactive.activeEntries());
        assertEquals(0, inactive.automaticEntries());
        assertEquals(0, inactive.manualEntries());
        assertEquals(0, inactive.maxAutomaticEntries());
        assertEquals(0L, inactive.automaticEvictions());

        BlocklistStatus active = new BlocklistStatus(91, 90, 1, 100, 40L);
        assertEquals(91, active.activeEntries());
        assertEquals(90, active.automaticEntries());
        assertEquals(1, active.manualEntries());
        assertEquals(100, active.maxAutomaticEntries());
        assertEquals(40L, active.automaticEvictions());

        BlocklistStatus emptyButCapped = new BlocklistStatus(0, 0, 0, 100, 5L);
        assertEquals(100, emptyButCapped.maxAutomaticEntries());
        assertEquals(5L, emptyButCapped.automaticEvictions());

        assertThrows(IllegalArgumentException.class, () -> new BlocklistStatus(-1, 0, 0, 100, 0L));
        assertThrows(IllegalArgumentException.class, () -> new BlocklistStatus(2, -1, 3, 100, 0L));
        assertThrows(IllegalArgumentException.class, () -> new BlocklistStatus(2, 1, -1, 100, 0L));
        assertThrows(IllegalArgumentException.class, () -> new BlocklistStatus(2, 1, 1, -1, 0L));
        assertThrows(IllegalArgumentException.class, () -> new BlocklistStatus(2, 1, 1, 100, -1L));
        assertThrows(IllegalArgumentException.class, () -> new BlocklistStatus(2, 1, 0, 100, 0L));
    }
}
