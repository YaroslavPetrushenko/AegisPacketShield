package dev.aegisps.guard;

import dev.aegisps.config.Settings;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdaptiveSessionBudgetTest {
    private static Settings bundledSettings() throws Exception {
        try (InputStream stream = AdaptiveSessionBudgetTest.class.getResourceAsStream("/config.yml")) {
            assertNotNull(stream, "bundled config.yml must be on the test classpath");
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return Settings.load(YamlConfiguration.loadConfiguration(reader));
            }
        }
    }

    private static int consume(TokenBucket bucket, int cap) {
        int granted = 0;
        while (granted < cap && bucket.tryAcquire()) {
            granted++;
        }
        return granted;
    }

    @Test
    void adaptiveScaleReconfiguresFramesBytesPacketsAndTypeBuckets() throws Exception {
        Settings settings = bundledSettings();
        ConnectionSession.Budgets budgets = new ConnectionSession.Budgets(7L, settings);
        budgets.applyAdaptiveScale(settings, 0.25);

        int frames = consume(budgets.frames, 200);
        assertTrue(frames >= 45 && frames <= 55, "frame burst should shrink from 200 to about 50, got " + frames);

        int packets = consume(budgets.packets, 300);
        assertTrue(packets >= 65 && packets <= 85, "packet burst should shrink from 300 to about 75, got " + packets);

        TokenBucket chat = budgets.limits.get("chat");
        assertNotNull(chat);
        assertTrue(chat.tryAcquire(), "scaled chat bucket still allows one immediate packet");
        assertTrue(!chat.tryAcquire(), "scaled chat burst should not allow a second immediate packet");

        int bytePermits = 0;
        while (bytePermits < 10 && budgets.bytes.tryAcquire(131_072)) {
            bytePermits++;
        }
        assertTrue(bytePermits < 10, "scaled byte bucket must reject a large burst");

        ConnectionSession.Budgets fullBuilder = new ConnectionSession.Budgets(8L, settings);
        int fullBuilderBurst = consume(fullBuilder.builderPlaces, 200);
        assertTrue(fullBuilderBurst >= 90 && fullBuilderBurst <= 110,
                "builder bucket burst should be use-item burst 25 x 4 = about 100, got "
                        + fullBuilderBurst);

        ConnectionSession.Budgets scaledBuilder = new ConnectionSession.Budgets(9L, settings);
        scaledBuilder.applyAdaptiveScale(settings, 0.25);
        int scaledBuilderBurst = consume(scaledBuilder.builderPlaces, 200);
        assertTrue(scaledBuilderBurst >= 20 && scaledBuilderBurst <= 30,
                "adaptive scale must also shrink the builder bucket to about 25, got "
                        + scaledBuilderBurst);
    }
}
