package dev.aegisps.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProxyStatusTest {
    @Test
    void activeRequiresBothBehindProxyAndForwardedAddresses() {
        assertTrue(new ProxyStatus(true, true, 0, 1L, 0L).active());
        assertFalse(new ProxyStatus(true, false, 0, 1L, 0L).active());
        assertFalse(new ProxyStatus(false, true, 0, 1L, 0L).active());
        assertFalse(ProxyStatus.inactive().active());
    }

    @Test
    void rejectsNegativeCounters() {
        assertThrows(IllegalArgumentException.class, () -> new ProxyStatus(true, true, -1, 0L, 0L));
        assertThrows(IllegalArgumentException.class, () -> new ProxyStatus(true, true, 0, -1L, 0L));
        assertThrows(IllegalArgumentException.class, () -> new ProxyStatus(true, true, 0, 0L, -1L));
    }
}
