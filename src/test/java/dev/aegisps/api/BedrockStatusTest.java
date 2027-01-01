package dev.aegisps.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BedrockStatusTest {
    @Test
    void inactiveAndActiveSnapshots() {
        BedrockStatus inactive = BedrockStatus.inactive();
        assertFalse(inactive.enabled());
        assertEquals(0, inactive.activeSessions());
        assertEquals(1.0, inactive.rateMultiplier());

        BedrockStatus active = new BedrockStatus(true, true, false, 2.0, 2);
        assertTrue(active.enabled());
        assertTrue(active.floodgateDetection());
        assertFalse(active.floodgateAvailable());
        assertEquals(2.0, active.rateMultiplier());
        assertEquals(2, active.activeSessions());
    }

    @Test
    void rejectsInvalidBedrockSnapshots() {
        assertThrows(IllegalArgumentException.class,
                () -> new BedrockStatus(true, true, false, 0.5, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new BedrockStatus(true, true, false, 2.0, -1));
        assertThrows(IllegalArgumentException.class,
                () -> new BedrockStatus(false, true, false, 2.0, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new BedrockStatus(true, true, false, Double.NaN, 0));
    }
}
