package dev.aegisps.api;

import java.time.Instant;
import java.util.Objects;

/**
 * Content-free record of one rejected packet, frame or compression check.
 * Chat, command, book and sign contents are never stored.
 */
public record ViolationRecord(
        Instant timestamp,
        String player,
        String ipGuardKey,
        String check,
        String detail
) {
    public ViolationRecord {
        Objects.requireNonNull(timestamp, "timestamp");
        Objects.requireNonNull(check, "check");
        player = player == null ? "unknown" : player;
        ipGuardKey = ipGuardKey == null ? "unknown" : ipGuardKey;
        detail = detail == null ? "" : detail;
    }
}
