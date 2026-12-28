package dev.aegisps.alert;

import java.util.Objects;

/** One persisted, generated security alert. It never contains player chat or book text. */
public record AlertRecord(long timestampMillis, String category, String message) {
    public AlertRecord {
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(message, "message");
    }
}
