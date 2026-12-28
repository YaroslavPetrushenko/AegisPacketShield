package dev.aegisps.antibot;

import dev.aegisps.config.Settings.AntiBotConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdaptiveRateControllerTest {
    private static final long SECOND = 1_000_000_000L;

    private static AntiBotConfig config(boolean enabled, boolean adaptive, double minScale,
                                         double saturation, int recoverySeconds) {
        return new AntiBotConfig(enabled, adaptive, minScale, saturation, recoverySeconds,
                false, 1.0, 86_400, 86_400, 50_000);
    }

    @Test
    void handshakePressureTightensInFivePercentStepsAndRecoversLinearly() {
        long[] clock = {0L};
        AdaptiveRateController controller = new AdaptiveRateController(
                config(true, true, 0.25, 4.0, 10), () -> clock[0]);

        assertEquals(1.0, controller.scale());
        assertTrue(controller.recordOverload(true), "first rejection engages adaptive limits");
        assertEquals(0.80, controller.scale(), 1e-9);
        assertFalse(controller.recordOverload(true));
        assertEquals(0.60, controller.scale(), 1e-9);
        assertFalse(controller.recordOverload(true));
        assertEquals(0.40, controller.scale(), 1e-9);
        assertFalse(controller.recordOverload(true));
        assertEquals(0.25, controller.scale(), 1e-9, "scale reaches but never falls below the floor");

        clock[0] = 5 * SECOND;
        assertEquals(0.60, controller.scale(), 1e-9, "half the recovery period leaves half the pressure");
        clock[0] = 9 * SECOND;
        assertEquals(0.90, controller.scale(), 1e-9);
        clock[0] = 10 * SECOND;
        assertEquals(1.0, controller.scale(), 1e-9, "full recovery returns 100% without a write");

        assertTrue(controller.recordOverload(true), "pressure after full recovery engages limits again");
        assertEquals(0.80, controller.scale(), 1e-9);
    }

    @Test
    void frameDropsCarryOneQuarterOfAHandshakeRejection() {
        long[] clock = {0L};
        AdaptiveRateController controller = new AdaptiveRateController(
                config(true, true, 0.20, 1.0, 10), () -> clock[0]);

        assertTrue(controller.recordOverload(false));
        assertEquals(0.80, controller.scale(), 1e-9);
        assertFalse(controller.recordOverload(false));
        assertFalse(controller.recordOverload(false));
        assertEquals(0.40, controller.scale(), 1e-9);
        assertFalse(controller.recordOverload(false));
        assertEquals(0.20, controller.scale(), 1e-9);
    }

    @Test
    void floorIsRespectedWhenItDoesNotAlignWithFivePercentSteps() {
        AdaptiveRateController controller = new AdaptiveRateController(
                config(true, true, 0.33, 1.0, 10), () -> 0L);
        controller.recordOverload(true);
        assertEquals(0.33, controller.scale(), 1e-9);
    }

    @Test
    void disabledOrNonAdaptiveModesStayAtFullScale() {
        long[] clock = {0L};
        for (AntiBotConfig cfg : new AntiBotConfig[]{
                config(false, true, 0.25, 4.0, 10),
                config(true, false, 0.25, 4.0, 10)}) {
            AdaptiveRateController controller = new AdaptiveRateController(cfg, () -> clock[0]);
            assertFalse(controller.recordOverload(true));
            assertFalse(controller.recordOverload(false));
            assertEquals(1.0, controller.scale());
        }
    }

    @Test
    void resetAndReconfigureClearPressure() {
        long[] clock = {0L};
        AdaptiveRateController controller = new AdaptiveRateController(
                config(true, true, 0.25, 4.0, 10), () -> clock[0]);
        controller.recordOverload(true);
        assertEquals(0.80, controller.scale(), 1e-9);
        controller.reset();
        assertEquals(1.0, controller.scale());
        assertTrue(controller.recordOverload(true));

        controller.reconfigure(config(true, true, 0.50, 4.0, 10));
        assertEquals(1.0, controller.scale());
        assertTrue(controller.recordOverload(true));
        assertEquals(0.85, controller.scale(), 1e-9);
    }
}
