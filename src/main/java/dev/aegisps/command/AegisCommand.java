package dev.aegisps.command;

import dev.aegisps.AegisPacketShieldPlugin;
import dev.aegisps.alert.AlertHistory;
import dev.aegisps.alert.AlertRecord;
import dev.aegisps.antibot.EscalatingBlockPolicy;
import dev.aegisps.api.AntiBotStatus;
import dev.aegisps.api.BlocklistStatus;
import dev.aegisps.api.BedrockStatus;
import dev.aegisps.api.BuilderStatus;
import dev.aegisps.api.ProxyStatus;
import dev.aegisps.api.ViolationRecord;
import dev.aegisps.config.MessageService;
import dev.aegisps.config.Settings;
import dev.aegisps.config.Settings.ConnectionGuardConfig;
import dev.aegisps.guard.ConnectionGuard;
import dev.aegisps.guard.ConnectionSession;
import dev.aegisps.guard.GuardMetrics;
import dev.aegisps.guard.GuardRuntime;
import dev.aegisps.guard.IpBlockStore;
import dev.aegisps.util.DurationParser;
import dev.aegisps.util.IpUtils;
import dev.aegisps.util.TimeFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Implements /aegisps (aliases /aps, /ag) and its tab completion. */
public final class AegisCommand implements CommandExecutor, TabCompleter {
    private static final int LIST_PAGE_SIZE = 8;
    private static final List<String> SUBCOMMANDS = List.of(
            "help", "status", "gui", "reload", "alerts", "banip", "unbanip", "listips", "strikes",
            "violations", "why", "debug", "panic");

    private final AegisPacketShieldPlugin plugin;
    private final GuardRuntime runtime;

    public AegisCommand(AegisPacketShieldPlugin plugin, GuardRuntime runtime) {
        this.plugin = plugin;
        this.runtime = runtime;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            help(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status" -> status(sender);
            case "gui" -> gui(sender);
            case "reload" -> reload(sender);
            case "alerts" -> alerts(sender, args);
            case "banip" -> banIp(sender, args);
            case "unbanip" -> unbanIp(sender, args);
            case "listips" -> listIps(sender, args);
            case "strikes" -> strikes(sender, args);
            case "violations" -> violations(sender, args);
            case "why" -> why(sender, args);
            case "debug" -> debug(sender, args);
            case "panic" -> panic(sender, args);
            default -> send(sender, "unknown-subcommand");
        }
        return true;
    }

    private boolean require(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return true;
        }
        send(sender, "no-permission");
        return false;
    }

    private void send(CommandSender sender, String key, String... placeholders) {
        sender.sendMessage(runtime.messages().prefixed(key, placeholders));
    }

    /** Continuation lines (status, list entries, help items) have no repeated prefix. */
    private void sendPlain(CommandSender sender, String key, String... placeholders) {
        sender.sendMessage(runtime.messages().component(key, placeholders));
    }

    private void help(CommandSender sender) {
        send(sender, "help-header");
        sendPlainIf(sender, "aegisps.command.status", "help-status");
        sendPlainIf(sender, "aegisps.command.status", "help-gui");
        sendPlainIf(sender, "aegisps.command.reload", "help-reload");
        sendPlainIf(sender, "aegisps.alerts", "help-alerts");
        sendPlainIf(sender, "aegisps.command.status", "help-alerts-history");
        sendPlainIf(sender, "aegisps.command.banip", "help-banip");
        sendPlainIf(sender, "aegisps.command.banip", "help-unbanip");
        sendPlainIf(sender, "aegisps.command.banip", "help-listips");
        sendPlainIf(sender, "aegisps.command.status", "help-strikes");
        sendPlainIf(sender, "aegisps.command.banip", "help-strikes-clear");
        sendPlainIf(sender, "aegisps.command.status", "help-why");
        sendPlainIf(sender, "aegisps.command.status", "help-violations");
        sendPlainIf(sender, "aegisps.command.debug", "help-debug");
        sendPlainIf(sender, "aegisps.command.panic", "help-panic");
        sendPlain(sender, "help-footer");
    }

    private void sendPlainIf(CommandSender sender, String permission, String key) {
        if (sender.hasPermission(permission)) {
            sendPlain(sender, key);
        }
    }

    private void status(CommandSender sender) {
        if (!require(sender, "aegisps.command.status")) {
            return;
        }
        MessageService messages = runtime.messages();
        Settings settings = runtime.settings();
        ConnectionGuard guard = runtime.guard();
        GuardMetrics metrics = runtime.metrics();
        ConnectionGuardConfig connection = settings.connectionGuard();
        boolean guardEffective = connection.enabled() && !connection.behindProxy();

        double tps = 20.0;
        double[] serverTps = Bukkit.getServer().getTPS();
        if (serverTps.length > 0) {
            tps = Math.min(20.0, Math.max(0.0, serverTps[0]));
        }
        send(sender, "status-header");
        sendPlain(sender, "status-tps",
                "tps", String.format(Locale.ROOT, "%.2f", tps),
                "online", Integer.toString(Bukkit.getOnlinePlayers().size()),
                "sessions", Integer.toString(runtime.sessionCount()));
        sendPlain(sender, "status-protect",
                "state", messages.raw(guardEffective ? "enabled-word" : "disabled-word"),
                "attack", messages.raw(guard.isUnderAttack() ? "attack-word" : "no-attack-word"),
                "panic", messages.raw(guard.isPanicActive() ? "panic-word" : "no-panic-word"));
        sendPlain(sender, "status-connections",
                "accepted", Long.toString(metrics.connectionsAccepted.sum()),
                "rejected", Long.toString(metrics.connectionsRejected.sum()),
                "blocked", Long.toString(metrics.rejectedBlockedIp.sum()),
                "rate", Long.toString(metrics.rejectedRateLimit.sum()),
                "attack", Long.toString(metrics.rejectedAttack.sum()),
                "capacity", Long.toString(metrics.rejectedCapacity.sum()));
        sendPlain(sender, "status-frames",
                "frames", Long.toString(metrics.framesTotal.sum()),
                "frame_violations", Long.toString(metrics.frameViolations.sum()),
                "global_drops", Long.toString(metrics.globalFrameDrops.sum()));
        sendPlain(sender, "status-packets",
                "packets", Long.toString(metrics.packetsTotal.sum()),
                "packet_rate", Long.toString(metrics.packetRateViolations.sum()),
                "payload", Long.toString(metrics.payloadViolations.sum()));
        Settings.ItemGuardConfig itemGuard = settings.packetGuard().itemGuard();
        sendPlain(sender, "status-items",
                "state", messages.raw(itemGuard.enabled() ? "enabled-word" : "disabled-word"),
                "policy", itemGuard.decodingPolicy().name().toLowerCase(Locale.ROOT),
                "violations", Long.toString(metrics.itemViolations.sum()),
                "denied", Long.toString(metrics.itemDecodeDenials.sum()));
        sendPlain(sender, "status-blocks",
                "blocked_ips", Integer.toString(guard.blockedIpCount()),
                "tracked_ips", Integer.toString(guard.trackedIpStates()),
                "auto_blocks", Long.toString(metrics.autoBlocks.sum()));
        BlocklistStatus blocklist = runtime.blocklistStatus();
        sendPlain(sender, "status-blocklist",
                "automatic", Integer.toString(blocklist.automaticEntries()),
                "manual", Integer.toString(blocklist.manualEntries()),
                "max", Integer.toString(blocklist.maxAutomaticEntries()),
                "evictions", Long.toString(blocklist.automaticEvictions()));
        AntiBotStatus antiBot = runtime.antiBotStatus();
        sendPlain(sender, "status-antibot",
                "state", messages.raw(antiBot.enabled() ? "enabled-word" : "disabled-word"),
                "scale", Integer.toString(antiBot.rateScalePercent()),
                "tightenings", Long.toString(antiBot.adaptiveTightenings()),
                "escalated", Long.toString(antiBot.escalatedBlocks()));
        BuilderStatus builder = runtime.builderStatus();
        sendPlain(sender, "status-builder",
                "state", messages.raw(builder.enabled() ? "enabled-word" : "disabled-word"),
                "auto", messages.raw(builder.autoDetect() ? "enabled-word" : "disabled-word"),
                "active", Integer.toString(builder.activeSessions()),
                "multiplier", Integer.toString((int) Math.round(builder.rateMultiplier() * 100.0)));
        BedrockStatus bedrock = runtime.bedrockStatus();
        sendPlain(sender, "status-bedrock",
                "state", messages.raw(bedrock.enabled() ? "enabled-word" : "disabled-word"),
                "detect", messages.raw(bedrock.floodgateDetection() ? "enabled-word" : "disabled-word"),
                "api", messages.raw(bedrock.floodgateAvailable() ? "bedrock-available" : "bedrock-unavailable"),
                "multiplier", Integer.toString((int) Math.round(bedrock.rateMultiplier() * 100.0)),
                "active", Integer.toString(bedrock.activeSessions()));
        sendPlain(sender, "status-strikes",
                "tracked", Integer.toString(runtime.trackedStrikeEntries()),
                "max", Integer.toString(settings.antiBot().maxStrikeEntries()),
                "evictions", Long.toString(runtime.strikeEvictions()));
        ProxyStatus proxy = runtime.proxyStatus();
        sendPlain(sender, "status-proxy",
                "behind", messages.raw(proxy.behindProxy() ? "enabled-word" : "disabled-word"),
                "forwarded", messages.raw(proxy.active() ? "enabled-word" : "disabled-word"),
                "trusted", proxy.trustedProxyRules() == 0
                        ? messages.raw("proxy-trusted-any")
                        : Integer.toString(proxy.trustedProxyRules()),
                "resolved", Long.toString(proxy.resolvedAddresses()),
                "denials", Long.toString(proxy.joinDenials()));
        sendPlain(sender, "status-end", "generation", Long.toString(guard.generation()));
    }

    private void reload(CommandSender sender) {
        if (!require(sender, "aegisps.command.reload")) {
            return;
        }
        long started = System.nanoTime();
        try {
            runtime.reloadFromDisk();
            runtime.flushState();
            long millis = Math.max(0L, (System.nanoTime() - started) / 1_000_000L);
            send(sender, "reload-success", "ms", Long.toString(millis));
        } catch (Exception e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            send(sender, "reload-failed", "error", reason);
        }
    }

    private void gui(CommandSender sender) {
        if (!require(sender, "aegisps.command.status")) {
            return;
        }
        if (!(sender instanceof Player player)) {
            send(sender, "player-only");
            return;
        }
        plugin.openHistoryGui(player);
    }

    private void alerts(CommandSender sender, String[] args) {
        if (args.length >= 2 && args[1].equalsIgnoreCase("history")) {
            alertsHistory(sender, args);
            return;
        }
        if (!require(sender, "aegisps.alerts")) {
            return;
        }
        if (args.length >= 2) {
            send(sender, "alerts-usage");
            return;
        }
        if (!(sender instanceof Player player)) {
            send(sender, "player-only");
            return;
        }
        boolean enabled = runtime.alerts().toggle(player);
        send(sender, enabled ? "alerts-enabled" : "alerts-disabled");
    }

    private void alertsHistory(CommandSender sender, String[] args) {
        if (!require(sender, "aegisps.command.status")) {
            return;
        }
        if (args.length > 3) {
            send(sender, "alerts-history-usage");
            return;
        }
        int page = 1;
        if (args.length == 3) {
            try {
                page = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                page = -1;
            }
        }
        AlertHistory history = runtime.alerts().history();
        int total = history.size();
        if (total == 0) {
            send(sender, "alerts-history-empty");
            return;
        }
        int pages = (total + LIST_PAGE_SIZE - 1) / LIST_PAGE_SIZE;
        if (page < 1 || page > pages) {
            send(sender, "alerts-history-invalid-page");
            return;
        }
        send(sender, "alerts-history-header",
                "page", Integer.toString(page),
                "pages", Integer.toString(pages),
                "total", Integer.toString(total));
        long now = System.currentTimeMillis();
        for (AlertRecord record : history.page(page, LIST_PAGE_SIZE)) {
            long ageSeconds = Math.max(1L,
                    (now - record.timestampMillis() + 999L) / 1000L);
            sendPlain(sender, "alerts-history-entry",
                    "age", TimeFormat.humanSeconds(ageSeconds),
                    "category", record.category(),
                    "message", record.message());
        }
        Settings.AlertConfig alerts = runtime.settings().alerts();
        sendPlain(sender, "alerts-history-footer",
                "page", Integer.toString(page),
                "pages", Integer.toString(pages),
                "days", Integer.toString(alerts.historyRetentionDays()),
                "max", Integer.toString(alerts.historyMaxEntries()));
    }

    private void banIp(CommandSender sender, String[] args) {
        if (!require(sender, "aegisps.command.banip")) {
            return;
        }
        if (args.length < 2) {
            send(sender, "help-banip");
            return;
        }
        MessageService messages = runtime.messages();
        String input = args[1];
        String ipKey = IpUtils.parseLiteralKey(input, runtime.settings().connectionGuard().ipv6PrefixLength());
        if (ipKey == null) {
            send(sender, "banip-invalid-ip", "input", input);
            return;
        }

        Duration duration = Duration.ZERO;
        String reason;
        if (args.length >= 3 && DurationParser.looksLikeDuration(args[2])) {
            duration = DurationParser.parse(args[2]);
            if (duration == null) {
                send(sender, "banip-invalid-duration", "input", args[2]);
                return;
            }
            reason = args.length >= 4 ? joinFrom(args, 3) : messages.format("reason-admin-default");
        } else {
            reason = args.length >= 3 ? joinFrom(args, 2) : messages.format("reason-admin-default");
        }

        long now = System.currentTimeMillis();
        long expiresAt = duration.isZero() ? 0L : now + duration.toMillis();
        runtime.blockIp(ipKey, expiresAt, reason);
        runtime.flushState();
        String durationText = duration.isZero()
                ? messages.raw("duration-permanent")
                : TimeFormat.humanSeconds(Math.max(1L, duration.toSeconds()));
        Component kick = messages.component("ip-banned-kick", "duration", durationText, "reason", reason);
        runtime.evictIp(ipKey, kick);
        send(sender, "banip-success", "ip", ipKey, "duration", durationText, "reason", reason);
        if (runtime.settings().connectionGuard().behindProxy()) {
            send(sender, "banip-proxy-warning");
        }
    }

    private void unbanIp(CommandSender sender, String[] args) {
        if (!require(sender, "aegisps.command.banip")) {
            return;
        }
        if (args.length < 2) {
            send(sender, "help-unbanip");
            return;
        }
        String ipKey = IpUtils.parseLiteralKey(args[1], runtime.settings().connectionGuard().ipv6PrefixLength());
        if (ipKey == null) {
            send(sender, "banip-invalid-ip", "input", args[1]);
            return;
        }
        boolean unblocked = runtime.unblockIp(ipKey);
        runtime.flushState();
        if (unblocked) {
            send(sender, "unbanip-success", "ip", ipKey);
        } else {
            send(sender, "unbanip-not-found", "ip", ipKey);
        }
    }

    private void listIps(CommandSender sender, String[] args) {
        if (!require(sender, "aegisps.command.banip")) {
            return;
        }
        MessageService messages = runtime.messages();
        List<IpBlockStore.BlockEntry> entries = runtime.blockedIps();
        if (entries.isEmpty()) {
            send(sender, "listips-empty");
            return;
        }
        int page = 1;
        if (args.length >= 2) {
            try {
                page = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                page = -1;
            }
        }
        int pages = (entries.size() + LIST_PAGE_SIZE - 1) / LIST_PAGE_SIZE;
        if (page < 1 || page > pages) {
            send(sender, "listips-invalid-page");
            return;
        }
        send(sender, "listips-header", "page", Integer.toString(page), "pages", Integer.toString(pages));
        long now = System.currentTimeMillis();
        int from = (page - 1) * LIST_PAGE_SIZE;
        int to = Math.min(entries.size(), from + LIST_PAGE_SIZE);
        for (int i = from; i < to; i++) {
            IpBlockStore.BlockEntry entry = entries.get(i);
            String durationText = entry.permanent()
                    ? messages.raw("duration-permanent")
                    : TimeFormat.humanSeconds(Math.max(1L, (entry.expiresAtMillis() - now + 999L) / 1000L));
            sendPlain(sender, "listips-entry", "ip", entry.ip(), "duration", durationText, "reason", entry.reason());
        }
        sendPlain(sender, "listips-footer", "page", Integer.toString(page), "pages", Integer.toString(pages));
    }

    private void strikes(CommandSender sender, String[] args) {
        if (args.length >= 2 && args[1].equalsIgnoreCase("clear")) {
            clearStrikes(sender, args);
            return;
        }
        if (!require(sender, "aegisps.command.status")) {
            return;
        }
        List<EscalatingBlockPolicy.StrikeEntry> entries = runtime.strikeEntries();
        if (entries.isEmpty()) {
            send(sender, "strikes-empty");
            return;
        }
        int page = 1;
        if (args.length >= 2) {
            try {
                page = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                page = -1;
            }
        }
        int pages = (entries.size() + LIST_PAGE_SIZE - 1) / LIST_PAGE_SIZE;
        if (page < 1 || page > pages) {
            send(sender, "strikes-invalid-page");
            return;
        }
        Settings settings = runtime.settings();
        send(sender, "strikes-header",
                "page", Integer.toString(page),
                "pages", Integer.toString(pages),
                "tracked", Integer.toString(runtime.trackedStrikeEntries()),
                "max", Integer.toString(settings.antiBot().maxStrikeEntries()),
                "evictions", Long.toString(runtime.strikeEvictions()));
        long now = System.currentTimeMillis();
        int from = (page - 1) * LIST_PAGE_SIZE;
        int to = Math.min(entries.size(), from + LIST_PAGE_SIZE);
        for (int i = from; i < to; i++) {
            EscalatingBlockPolicy.StrikeEntry entry = entries.get(i);
            long ageSeconds = Math.max(1L, (now - entry.lastOffenseMillis() + 999L) / 1000L);
            sendPlain(sender, "strikes-entry",
                    "ip", entry.ipKey(),
                    "strikes", Integer.toString(entry.strikes()),
                    "age", TimeFormat.humanSeconds(ageSeconds));
        }
        sendPlain(sender, "strikes-footer", "page", Integer.toString(page), "pages", Integer.toString(pages));
    }

    private void clearStrikes(CommandSender sender, String[] args) {
        if (!require(sender, "aegisps.command.banip")) {
            return;
        }
        if (args.length == 2) {
            int removed = runtime.clearStrikeHistory();
            if (removed > 0) {
                runtime.flushState();
            }
            if (removed == 0) {
                send(sender, "strikes-clear-empty");
            } else {
                send(sender, "strikes-cleared-all", "count", Integer.toString(removed));
            }
            return;
        }
        if (args.length != 3) {
            send(sender, "strikes-clear-usage");
            return;
        }
        String ipKey = IpUtils.parseLiteralKey(
                args[2], runtime.settings().connectionGuard().ipv6PrefixLength());
        if (ipKey == null) {
            send(sender, "strikes-clear-invalid-ip");
            return;
        }
        boolean cleared = runtime.clearStrikeHistory(ipKey);
        if (cleared) {
            runtime.flushState();
            send(sender, "strikes-cleared-ip", "ip", ipKey);
        } else {
            send(sender, "strikes-clear-missing-ip", "ip", ipKey);
        }
    }

    private void violations(CommandSender sender, String[] args) {
        if (!require(sender, "aegisps.command.status")) {
            return;
        }
        List<ViolationRecord> records = runtime.recentViolations(256);
        if (records.isEmpty()) {
            send(sender, "violations-empty");
            return;
        }
        int page = 1;
        if (args.length >= 2) {
            try {
                page = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                page = -1;
            }
        }
        int pages = (records.size() + LIST_PAGE_SIZE - 1) / LIST_PAGE_SIZE;
        if (page < 1 || page > pages) {
            send(sender, "violations-invalid-page");
            return;
        }
        send(sender, "violations-header",
                "page", Integer.toString(page),
                "pages", Integer.toString(pages),
                "total", Integer.toString(records.size()));
        long now = System.currentTimeMillis();
        int from = (page - 1) * LIST_PAGE_SIZE;
        int to = Math.min(records.size(), from + LIST_PAGE_SIZE);
        for (int i = from; i < to; i++) {
            ViolationRecord record = records.get(i);
            long ageSeconds = Math.max(1L,
                    (now - record.timestamp().toEpochMilli() + 999L) / 1000L);
            sendPlain(sender, "violations-entry",
                    "age", TimeFormat.humanSeconds(ageSeconds),
                    "player", record.player(),
                    "ip", record.ipGuardKey(),
                    "check", record.check(),
                    "detail", record.detail());
        }
        sendPlain(sender, "violations-footer",
                "page", Integer.toString(page), "pages", Integer.toString(pages));
    }

    private void why(CommandSender sender, String[] args) {
        if (!require(sender, "aegisps.command.status")) {
            return;
        }
        if (args.length != 2) {
            send(sender, "why-usage");
            return;
        }
        String raw = args[1].trim();
        int prefix = runtime.settings().connectionGuard().ipv6PrefixLength();
        String key = IpUtils.parseLiteralKey(raw, prefix);
        if (key == null
                && (runtime.isBlocked(raw)
                || runtime.strikeEntries().stream().anyMatch(entry -> entry.ipKey().equals(raw)))) {
            key = raw;
        }
        if (key == null) {
            send(sender, "why-invalid-ip");
            return;
        }
        MessageService messages = runtime.messages();
        Settings.ConnectionGuardConfig connection = runtime.settings().connectionGuard();
        long now = System.currentTimeMillis();
        String resolvedKey = key;
        IpBlockStore.BlockEntry block = runtime.blockedIps().stream()
                .filter(entry -> entry.ip().equals(resolvedKey)).findFirst().orElse(null);
        EscalatingBlockPolicy.StrikeEntry strike = runtime.strikeEntries().stream()
                .filter(entry -> entry.ipKey().equals(resolvedKey)).findFirst().orElse(null);
        List<ViolationRecord> violations = runtime.recentViolations(256).stream()
                .filter(record -> record.ipGuardKey().equals(resolvedKey)).toList();

        send(sender, "why-header", "ip", raw, "key", key);
        boolean whitelisted = connection.whitelist().contains("*") || connection.whitelist().contains(key);
        sendPlain(sender, "why-whitelist",
                "value", messages.raw(whitelisted ? "enabled-word" : "disabled-word"));
        if (block == null) {
            sendPlain(sender, "why-block-none");
        } else {
            String duration = block.permanent()
                    ? messages.raw("duration-permanent")
                    : TimeFormat.humanSeconds(Math.max(1L, (block.expiresAtMillis() - now + 999L) / 1000L));
            sendPlain(sender, block.automatic() ? "why-block-auto" : "why-block-manual",
                    "reason", block.reason(), "duration", duration);
        }
        if (strike == null) {
            sendPlain(sender, "why-strikes-none");
        } else {
            sendPlain(sender, "why-strikes",
                    "count", Integer.toString(strike.strikes()),
                    "age", TimeFormat.humanSeconds(Math.max(1L,
                            (now - strike.lastOffenseMillis() + 999L) / 1000L)));
        }
        if (violations.isEmpty()) {
            sendPlain(sender, "why-violations-none");
        } else {
            ViolationRecord latest = violations.get(0);
            long ageSeconds = Math.max(1L,
                    (now - latest.timestamp().toEpochMilli() + 999L) / 1000L);
            sendPlain(sender, "why-violations",
                    "count", Integer.toString(violations.size()),
                    "check", latest.check(),
                    "age", TimeFormat.humanSeconds(ageSeconds));
        }
    }

    private void debug(CommandSender sender, String[] args) {
        if (!require(sender, "aegisps.command.debug")) {
            return;
        }
        if (args.length < 2) {
            send(sender, "help-debug");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            send(sender, "debug-player-not-found", "player", args[1]);
            return;
        }
        int seconds = 60;
        if (args.length >= 3) {
            try {
                seconds = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                send(sender, "help-debug");
                return;
            }
        }
        if (seconds < 0 || seconds > 3600) {
            send(sender, "help-debug");
            return;
        }
        ConnectionSession session = runtime.sessionFor(target);
        if (session == null) {
            send(sender, "debug-unavailable", "player", target.getName());
            return;
        }
        if (seconds == 0) {
            session.disableDebug();
            send(sender, "debug-disabled", "player", target.getName());
        } else {
            session.enableDebug(seconds, runtime.settings().packetGuard().debugLogMaxPackets());
            send(sender, "debug-enabled", "player", target.getName(), "seconds", Integer.toString(seconds));
            plugin.getLogger().info("AegisPacketShield: packet debug log enabled for " + target.getName()
                    + " for " + seconds + "s (limit " + runtime.settings().packetGuard().debugLogMaxPackets()
                    + " packets; file logs/packet-debug-*.log)");
        }
    }

    private void panic(CommandSender sender, String[] args) {
        if (!require(sender, "aegisps.command.panic")) {
            return;
        }
        MessageService messages = runtime.messages();
        ConnectionGuard guard = runtime.guard();
        ConnectionGuardConfig connection = runtime.settings().connectionGuard();
        boolean available = connection.enabled() && !connection.behindProxy();
        if (args.length == 1) {
            if (guard.isPanicActive()) {
                send(sender, "panic-status-on", "seconds", Long.toString(guard.panicRemainingSeconds()));
            } else {
                send(sender, "panic-status-off");
            }
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        if (action.equals("off")) {
            guard.stopPanic();
            guard.resetAttackMode();
            send(sender, "panic-disabled");
            return;
        }
        if (!action.equals("on")) {
            send(sender, "panic-usage");
            return;
        }
        if (!available) {
            send(sender, "panic-unavailable");
            return;
        }
        int seconds = runtime.settings().attackMode().durationSeconds();
        if (args.length >= 3) {
            try {
                seconds = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                send(sender, "panic-usage");
                return;
            }
            if (seconds < 1 || seconds > 86_400) {
                send(sender, "panic-usage");
                return;
            }
        }
        guard.startPanic(seconds);
        send(sender, "panic-enabled", "seconds", Integer.toString(seconds));
        plugin.getLogger().warning("AegisPacketShield: administrator " + sender.getName()
                + " enabled panic mode for " + seconds + "s.");
    }

    private static String joinFrom(String[] args, int from) {
        return String.join(" ", Arrays.copyOfRange(args, from, args.length));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> result = new ArrayList<>();
            for (String sub : SUBCOMMANDS) {
                String permission = permissionFor(sub);
                boolean allowed = permission == null || sender.hasPermission(permission)
                        || (sub.equals("strikes") && sender.hasPermission("aegisps.command.banip"))
                        || (sub.equals("alerts") && sender.hasPermission("aegisps.command.status"));
                if (allowed
                        && sub.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    result.add(sub);
                }
            }
            return result;
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            String prefix = args[1].toLowerCase(Locale.ROOT);
            if (sub.equals("debug") && sender.hasPermission("aegisps.command.debug")) {
                return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), prefix);
            }
            if (sub.equals("panic") && sender.hasPermission("aegisps.command.panic")) {
                return filter(List.of("on", "off"), prefix);
            }
            if (sub.equals("unbanip") && sender.hasPermission("aegisps.command.banip")) {
                return filter(runtime.blockedIps().stream().map(IpBlockStore.BlockEntry::ip).toList(), prefix);
            }
            if (sub.equals("strikes") && sender.hasPermission("aegisps.command.banip")) {
                return filter(List.of("clear"), prefix);
            }
            if (sub.equals("alerts") && sender.hasPermission("aegisps.command.status")) {
                return filter(List.of("history"), prefix);
            }
            if (sub.equals("why") && sender.hasPermission("aegisps.command.status")) {
                List<String> keys = new ArrayList<>();
                runtime.blockedIps().forEach(entry -> keys.add(entry.ip()));
                runtime.strikeEntries().forEach(entry -> {
                    if (!keys.contains(entry.ipKey())) {
                        keys.add(entry.ipKey());
                    }
                });
                return filter(keys, prefix);
            }
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("strikes")
                && args[1].equalsIgnoreCase("clear")
                && sender.hasPermission("aegisps.command.banip")) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            return filter(runtime.strikeEntries().stream()
                    .map(EscalatingBlockPolicy.StrikeEntry::ipKey).toList(), prefix);
        }
        return List.of();
    }

    private static String permissionFor(String sub) {
        return switch (sub) {
            case "help" -> null;
            case "status", "gui", "strikes", "violations", "why" -> "aegisps.command.status";
            case "reload" -> "aegisps.command.reload";
            case "alerts" -> "aegisps.alerts";
            case "banip", "unbanip", "listips" -> "aegisps.command.banip";
            case "debug" -> "aegisps.command.debug";
            case "panic" -> "aegisps.command.panic";
            default -> "aegisps.admin";
        };
    }

    private static List<String> filter(List<String> values, String prefix) {
        List<String> result = new ArrayList<>();
        for (String value : values) {
            if (value.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                result.add(value);
            }
        }
        return result;
    }
}
