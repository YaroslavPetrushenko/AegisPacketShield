package dev.aegisps.alert;

import dev.aegisps.config.Settings;

import java.io.File;
import java.util.Objects;
import java.util.logging.Logger;

/** Shared persistence and optional webhook delivery for both alert services. */
public final class AlertJournal implements AutoCloseable {
    private final AlertHistory history;
    private final AlertWebhook webhook;

    public AlertJournal(Logger logger, File dataFolder, Settings.AlertConfig config) {
        Objects.requireNonNull(logger, "logger");
        Objects.requireNonNull(dataFolder, "dataFolder");
        Objects.requireNonNull(config, "config");
        this.history = new AlertHistory(
                new File(dataFolder, AlertHistory.FILE_NAME),
                logger,
                config.historyEnabled(),
                config.historyRetentionDays(),
                config.historyMaxEntries()
        );
        this.webhook = new AlertWebhook(logger, config.webhookUrl());
    }

    public void configure(Settings.AlertConfig config) {
        Objects.requireNonNull(config, "config");
        history.configure(
                config.historyEnabled(),
                config.historyRetentionDays(),
                config.historyMaxEntries(),
                System.currentTimeMillis()
        );
        webhook.setUrl(config.webhookUrl());
    }

    /**
     * Adds one already-rendered, content-free alert to history and queues an
     * optional webhook notification. History and webhook have independent
     * enable switches; neither call blocks on disk or network I/O.
     */
    public void record(String category, String plainMessage) {
        history.record(category, plainMessage);
        webhook.send(plainMessage);
    }

    public AlertHistory history() {
        return history;
    }

    public boolean webhookConfigured() {
        return webhook.isConfigured();
    }

    @Override
    public void close() {
        webhook.close();
        history.close();
    }
}
