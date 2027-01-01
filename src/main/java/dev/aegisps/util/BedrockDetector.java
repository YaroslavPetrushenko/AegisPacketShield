package dev.aegisps.util;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Optional Floodgate integration by reflection. No Floodgate class is linked
 * at build time; a missing plugin or API simply leaves detection unavailable.
 */
public final class BedrockDetector {
    private static final Method GET_INSTANCE;
    private static final Method IS_FLOODGATE_PLAYER;

    static {
        Method instance = null;
        Method predicate = null;
        try {
            Class<?> api = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            instance = api.getMethod("getInstance");
            predicate = api.getMethod("isFloodgatePlayer", UUID.class);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            instance = null;
            predicate = null;
        }
        GET_INSTANCE = instance;
        IS_FLOODGATE_PLAYER = predicate;
    }

    private BedrockDetector() {
    }

    /** True when the Floodgate API classes needed for lookup are present. */
    public static boolean available() {
        return GET_INSTANCE != null && IS_FLOODGATE_PLAYER != null;
    }

    /**
     * Returns whether Floodgate identifies this player as Bedrock. Any missing
     * API, unloaded Floodgate instance or reflection failure fails closed to
     * false (the player keeps the normal Java profile).
     */
    public static boolean isBedrock(UUID playerId) {
        if (playerId == null || !available()) {
            return false;
        }
        try {
            Object api = GET_INSTANCE.invoke(null);
            if (api == null) {
                return false;
            }
            Object result = IS_FLOODGATE_PLAYER.invoke(api, playerId);
            return Boolean.TRUE.equals(result);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }
}
