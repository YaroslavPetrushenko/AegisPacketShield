package dev.aegisps.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuilderStatusTest {
    @Test
    void inactiveAndActiveSnapshots() {
        BuilderStatus inactive = BuilderStatus.inactive();
        assertFalse(inactive.enabled());
        assertEquals(0, inactive.activeSessions());
        assertEquals(1.0, inactive.rateMultiplier());

        BuilderStatus active = new BuilderStatus(true, true, 10, 2, 30, 4.0, 3);
        assertTrue(active.enabled());
        assertTrue(active.autoDetect());
        assertEquals(10, active.placeThreshold());
        assertEquals(2, active.windowSeconds());
        assertEquals(30, active.idleSeconds());
        assertEquals(4.0, active.rateMultiplier());
        assertEquals(3, active.activeSessions());
    }

    @Test
    void rejectsInvalidBuilderSnapshots() {
        assertThrows(IllegalArgumentException.class,
                () -> new BuilderStatus(true, true, -1, 2, 30, 4.0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new BuilderStatus(true, true, 10, 0, 30, 4.0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new BuilderStatus(true, true, 10, 2, 30, 0.0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new BuilderStatus(true, true, 10, 2, 30, 4.0, -1));
        assertThrows(IllegalArgumentException.class,
                () -> new BuilderStatus(false, true, 10, 2, 30, 4.0, 1));
    }
}
