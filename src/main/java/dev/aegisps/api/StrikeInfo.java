package dev.aegisps.api;

import java.time.Instant;
import java.util.Objects;

/** Immutable view of one active escalating-block strike entry. */
public record StrikeInfo(
        String ipGuardKey,
        int strikes,
        Instant lastOffense
) {
    public StrikeInfo {
        Objects.requireNonNull(ipGuardKey, "ipGuardKey");
        if (ipGuardKey.isBlank()) {
            throw new IllegalArgumentException("ipGuardKey must not be blank");
        }
        if (strikes < 1) {
            throw new IllegalArgumentException("strikes must be at least 1");
        }
        Objects.requireNonNull(lastOffense, "lastOffense");
    }
}
