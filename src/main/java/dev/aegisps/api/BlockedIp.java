package dev.aegisps.api;

import java.time.Instant;
import java.util.Objects;

/** Immutable view of one active IP block. {@code expiresAt} is null for a permanent block. */
public record BlockedIp(
        String ipGuardKey,
        String reason,
        Instant createdAt,
        Instant expiresAt
) {
    public BlockedIp {
        Objects.requireNonNull(ipGuardKey, "ipGuardKey");
        reason = reason == null ? "" : reason;
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public boolean permanent() {
        return expiresAt == null;
    }
}
