package dev.aegisps.guard;

import dev.aegisps.AegisPacketShieldPlugin;
import dev.aegisps.alert.AlertService;
import dev.aegisps.api.ViolationRecord;
import dev.aegisps.api.AntiBotStatus;
import dev.aegisps.api.BlocklistStatus;
import dev.aegisps.api.BedrockStatus;
import dev.aegisps.api.BuilderStatus;
import dev.aegisps.api.ProxyStatus;
import dev.aegisps.antibot.EscalatingBlockPolicy;
import dev.aegisps.antibot.EscalatingBlockStore;
import dev.aegisps.config.MessageService;
import dev.aegisps.config.Settings;
import dev.aegisps.log.PacketDebugLogger;
import dev.aegisps.proxy.ProxyAddressResolver;
import dev.aegisps.util.ServerScheduling;
import dev.aegisps.util.Reflect;
import dev.aegisps.util.TimeFormat;
import dev.aegisps.util.BedrockDetector;
import dev.aegisps.util.PunishCommands;
import io.netty.channel.Channel;
import io.netty.channel.ChannelPipeline;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerLoginEvent;

import java.io.File;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Glue between Netty handlers, the connection guard, alerts, commands and the
 * Bukkit main thread. All mutable runtime state lives here.
 */
public final class GuardRuntime {
    public static final String FRAME_HANDLER = "aegisps_frame";
    public static final String ITEM_DECODE_GUARD = "aegisps_item_decode";
    public static final String PACKET_HANDLER = "aegisps_packets";
    public static final String PRE_DECOMPRESS_HANDLER = "aegisps_pre_decompress";

    private final AegisPacketShieldPlugin plugin;
    private final GuardMetrics metrics;
    private final AlertService alerts;
    private final PacketDebugLogger debugLogger;
    private final IpBlockStore blockStore;
    private final ConnectionGuard guard;
    private final ViolationLog violations = new ViolationLog(ViolationLog.DEFAULT_CAPACITY);
    private final Set<ConnectionSession> sessions = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean bindingWarned = new AtomicBoolean();
    private final AtomicLong lastInspectionWarning = new AtomicLong(Long.MIN_VALUE);
    private final AtomicLong lastProxyWarning = new AtomicLong(Long.MIN_VALUE);
    private final Object proxyBindLock = new Object();

    private volatile MessageService messages;
    private volatile boolean active = true;

    public GuardRuntime(
            AegisPacketShieldPlugin plugin,
            Settings settings,
            MessageService messages,
            PacketDebugLogger debugLogger
    ) {
        this.plugin = plugin;
        this.messages = messages;
        this.debugLogger = debugLogger;
        this.metrics = new GuardMetrics();
        this.alerts = new AlertService(plugin, () -> this.messages, settings.alerts());
        this.blockStore = new IpBlockStore(new File(plugin.getDataFolder(), "blocked-ips.yml"), plugin.getLogger());
        this.blockStore.load();
        this.blockStore.enforceAutomaticLimit(
                settings.connectionGuard().autoBlock().maxEntries(), System.currentTimeMillis());
        this.blockStore.saveIfDirty();
        EscalatingBlockStore escalationStore = new EscalatingBlockStore(
                new File(plugin.getDataFolder(), "block-strikes.yml"), plugin.getLogger());
        this.guard = new ConnectionGuard(settings, blockStore, escalationStore, metrics, alerts, System::nanoTime);
    }

    public boolean isActive() {
        return active;
    }

    public Settings settings() {
        return guard.settings();
    }

    public MessageService messages() {
        return messages;
    }

    public GuardMetrics metrics() {
        return metrics;
    }

    public AntiBotStatus antiBotStatus() {
        Settings current = guard.settings();
        return new AntiBotStatus(
                current.antiBot().enabled(),
                guard.adaptiveScale(),
                metrics.adaptiveTightenings.sum(),
                metrics.escalatedBlocks.sum());
    }

    public BuilderStatus builderStatus() {
        Settings current = guard.settings();
        Settings.BuilderModeConfig builder = current.packetGuard().builderMode();
        int active = 0;
        if (builder.enabled()) {
            long now = System.nanoTime();
            for (ConnectionSession session : sessions) {
                if (!session.isClosing() && session.builderActive(current, now)) {
                    active++;
                }
            }
        }
        return new BuilderStatus(
                builder.enabled(),
                builder.autoDetect(),
                builder.placeThreshold(),
                builder.windowSeconds(),
                builder.idleSeconds(),
                builder.rateMultiplier(),
                active
        );
    }

    public BedrockStatus bedrockStatus() {
        Settings current = guard.settings();
        Settings.BedrockProfileConfig bedrock = current.packetGuard().bedrockProfile();
        int active = 0;
        if (bedrock.enabled()) {
            for (ConnectionSession session : sessions) {
                if (!session.isClosing() && session.isBedrockProfile()) {
                    active++;
                }
            }
        }
        return new BedrockStatus(
                bedrock.enabled(),
                bedrock.detectFloodgate(),
                BedrockDetector.available(),
                bedrock.rateMultiplier(),
                active
        );
    }

    public List<EscalatingBlockPolicy.StrikeEntry> strikeEntries() {
        return guard.strikeEntries();
    }

    public int trackedStrikeEntries() {
        return guard.trackedStrikeEntries();
    }

    public long strikeEvictions() {
        return guard.strikeEvictions();
    }

    public int clearStrikeHistory() {
        return guard.clearStrikeHistory();
    }

    public boolean clearStrikeHistory(String ipKey) {
        return guard.clearStrikeHistory(ipKey);
    }

    public int maxStrikeEntries() {
        return guard.maxStrikeEntries();
    }

    public ProxyStatus proxyStatus() {
        Settings current = guard.settings();
        return new ProxyStatus(
                current.connectionGuard().behindProxy(),
                current.proxy().useForwardedAddress(),
                current.proxy().trustedProxies().size(),
                metrics.proxyAddressesResolved.sum(),
                metrics.proxyJoinDenials.sum());
    }

    public void flushState() {
        guard.flush();
    }

    public ConnectionGuard guard() {
        return guard;
    }

    public AlertService alerts() {
        return alerts;
    }

    public PacketDebugLogger debugLogger() {
        return debugLogger;
    }

    public int sessionCount() {
        return sessions.size();
    }

    /** Adds or replaces a persistent block. Used by /aps banip and tests. */
    public boolean blockIp(String ipKey, long expiresAtMillis, String reason) {
        return blockStore.block(ipKey, expiresAtMillis, reason, System.currentTimeMillis());
    }

    public boolean unblockIp(String ipKey) {
        return guard.unblockIp(ipKey);
    }

    public List<IpBlockStore.BlockEntry> blockedIps() {
        return blockStore.list(System.currentTimeMillis());
    }

    public BlocklistStatus blocklistStatus() {
        IpBlockStore.Stats stats = blockStore.stats(System.currentTimeMillis());
        return new BlocklistStatus(
                stats.activeEntries(),
                stats.automaticEntries(),
                stats.manualEntries(),
                guard.settings().connectionGuard().autoBlock().maxEntries(),
                stats.automaticEvictions());
    }

    public boolean isBlocked(String ipKey) {
        return blockStore.isBlocked(ipKey, System.currentTimeMillis());
    }

    public List<ViolationRecord> recentViolations(int limit) {
        return violations.recent(limit);
    }

    /**
     * Called on the Netty event loop from GuardChannelInitializer. Registers
     * the session for cleanup as soon as the channel's close future fires.
     */
    public ConnectionSession openSession(Channel channel) {
        ConnectionSession session = guard.openSession(channel);
        if (session == null) {
            return null;
        }
        channel.attr(ConnectionSession.ATTRIBUTE).set(session);
        sessions.add(session);
        channel.closeFuture().addListener(future -> onSessionClosed(session));
        return session;
    }

    private void onSessionClosed(ConnectionSession session) {
        sessions.remove(session);
        session.channel().attr(ConnectionSession.ATTRIBUTE).set(null);
        session.release();
    }

    /**
     * @param kick whether to deliver the configured kick screen before closing
     */
    public void handleViolation(ConnectionSession session, String check, String detail, boolean kick) {
        if (!active) {
            session.closeNow();
            return;
        }
        violations.add(new ViolationRecord(Instant.now(), session.playerName(), session.ipKey(), check, detail));
        Settings settings = guard.settings();
        boolean autoBlockEligible = session.ipTracked()
                || (session.forwardedAddress() && !guard.isWhitelisted(session.ipKey()));
        if (autoBlockEligible && settings.connectionGuard().autoBlock().enabled()
                && settings.connectionGuard().autoBlock().blockOnPacketViolation()) {
            guard.autoBlockIp(session.ipKey(),
                    "packet exploit: " + check,
                    settings.connectionGuard().autoBlock().durationSeconds());
        }
        alerts.alert("packet", "alert-packet",
                "player", session.playerName(),
                "ip", session.ipKey(),
                "check", check,
                "detail", detail);
        if (!kick) {
            session.closeNow();
            return;
        }
        UUID playerId = session.playerId();
        if (playerId == null) {
            session.closeNow();
            return;
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            session.closeNow();
            return;
        }
        Runnable kickTask = () -> {
            if (!active) {
                session.closeNow();
                return;
            }
            Player current = Bukkit.getPlayer(playerId);
            if (current != null && current.isOnline()) {
                try {
                    current.kick(messages.component("kick", "check", check, "detail", detail));
                } catch (RuntimeException e) {
                    session.closeNow();
                }
            } else {
                session.closeNow();
            }
        };
        if (!ServerScheduling.runForPlayer(plugin, player, kickTask)) {
            session.closeNow();
        }
    }

    /** Runs one validated operator punish command after a rate-policy kick. */
    public void runPunishCommand(ConnectionSession session, String check, String template) {
        if (!active || template == null || template.isBlank()) {
            return;
        }
        String command = PunishCommands.expand(template, session.playerName(), check);
        if (command.isEmpty()) {
            return;
        }
        ServerScheduling.runGlobal(plugin, () -> {
            if (!active) {
                return;
            }
            try {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
            } catch (RuntimeException failure) {
                plugin.getLogger().warning("AegisPacketShield: configured punish command failed ("
                        + failure.getClass().getSimpleName() + ")");
            }
        });
    }

    public void reload(Settings newSettings, MessageService newMessages) {
        this.messages = newMessages;
        alerts.configure(newSettings.alerts());
        guard.reload(newSettings);
        for (Player player : Bukkit.getOnlinePlayers()) {
            ConnectionSession session = sessionFor(player);
            if (session != null) {
                ServerScheduling.runForPlayer(plugin, player,
                        () -> session.refreshBypass(player, newSettings));
            }
        }
    }

    /**
     * Called from PlayerLoginEvent before the player enters the world. This is
     * the preferred proxy gate on Folia because disallowing login avoids kicking
     * a connection that is still being placed into a region.
     */
    public void handleProxyLogin(PlayerLoginEvent event) {
        Settings current = guard.settings();
        if (!current.connectionGuard().behindProxy() || !current.proxy().useForwardedAddress()) {
            return;
        }
        InetAddress peerAddress = event.getRealAddress();
        InetAddress clientAddress = event.getAddress();
        if (peerAddress == null || clientAddress == null) {
            return;
        }
        String forwardedKey = resolveForwardedClientKey(new InetSocketAddress(peerAddress, 0),
                clientAddress, current);
        if (forwardedKey == null) {
            return;
        }
        ConnectionSession session = sessionFor(event.getPlayer());
        if (session != null) {
            ProxyGate gate = checkProxyGate(session, forwardedKey, current);
            if (gate.decision() == ProxyDecision.BLOCKED) {
                session.beginClosing();
                event.disallow(PlayerLoginEvent.Result.KICK_BANNED, blockMessage(gate.blockedEntry()));
            } else if (gate.decision() == ProxyDecision.LIMIT) {
                session.beginClosing();
                event.disallow(PlayerLoginEvent.Result.KICK_OTHER, limitMessage(gate.limit(), forwardedKey));
            }
            return;
        }
        // The Netty session may not be reachable yet on Folia. Deny blocklisted
        // clients and obvious limit violations at login; the join callback still
        // reserves the slot atomically when this early check cannot decide.
        IpBlockStore.BlockEntry blockedEntry = blockStore.get(forwardedKey, System.currentTimeMillis());
        if (blockedEntry != null) {
            metrics.proxyJoinDenials.increment();
            event.disallow(PlayerLoginEvent.Result.KICK_BANNED, blockMessage(blockedEntry));
            return;
        }
        Settings.ConnectionGuardConfig connection = current.connectionGuard();
        int limit = connection.maxConnectionsPerIp();
        boolean whitelisted = connection.whitelist().contains("*")
                || connection.whitelist().contains(forwardedKey);
        if (limit > 0 && !whitelisted) {
            int active = 0;
            for (ConnectionSession other : sessions) {
                if (other.forwardedAddress() && forwardedKey.equals(other.ipKey()) && !other.isClosing()) {
                    active++;
                }
            }
            if (active >= limit) {
                metrics.proxyJoinDenials.increment();
                event.disallow(PlayerLoginEvent.Result.KICK_OTHER, limitMessage(limit, forwardedKey));
            }
        }
    }

    /** Called from PlayerJoinEvent on the main thread; fallback when login-time session lookup was unavailable. */
    public void bindPlayer(Player player) {
        ConnectionSession session = sessionFor(player);
        if (session == null) {
            return;
        }
        Settings current = guard.settings();
        session.bind(player, current);
        if (!current.connectionGuard().behindProxy() || !current.proxy().useForwardedAddress()) {
            return;
        }
        if (session.forwardedAddress()) {
            // The login event already checked the blocklist and per-IP limit.
            IpBlockStore.BlockEntry lateBlock = blockStore.get(session.ipKey(), System.currentTimeMillis());
            if (lateBlock != null) {
                metrics.proxyJoinDenials.increment();
                denyProxyJoin(session, player, blockMessage(lateBlock));
            }
            return;
        }
        InetSocketAddress playerAddress = player.getAddress();
        String forwardedKey = resolveForwardedClientKey(session.channel().remoteAddress(),
                playerAddress == null ? null : playerAddress.getAddress(), current);
        if (forwardedKey == null) {
            return;
        }
        ProxyGate gate = checkProxyGate(session, forwardedKey, current);
        if (gate.decision() == ProxyDecision.BLOCKED) {
            denyProxyJoin(session, player, blockMessage(gate.blockedEntry()));
        } else if (gate.decision() == ProxyDecision.LIMIT) {
            denyProxyJoin(session, player, limitMessage(gate.limit(), forwardedKey));
        }
    }

    private ProxyGate checkProxyGate(ConnectionSession session, String forwardedKey, Settings current) {
        Settings.ConnectionGuardConfig connection = current.connectionGuard();
        int limit = connection.maxConnectionsPerIp();
        synchronized (proxyBindLock) {
            long now = System.currentTimeMillis();
            IpBlockStore.BlockEntry blockedEntry = blockStore.get(forwardedKey, now);
            if (blockedEntry != null) {
                session.applyForwardedAddress(forwardedKey);
                metrics.proxyJoinDenials.increment();
                return new ProxyGate(ProxyDecision.BLOCKED, blockedEntry, limit);
            }
            int active = 0;
            boolean whitelisted = connection.whitelist().contains("*")
                    || connection.whitelist().contains(forwardedKey);
            if (limit > 0 && !whitelisted) {
                for (ConnectionSession other : sessions) {
                    if (other != session && other.forwardedAddress()
                            && forwardedKey.equals(other.ipKey()) && !other.isClosing()) {
                        active++;
                    }
                }
            }
            if (limit > 0 && !whitelisted && active >= limit) {
                session.applyForwardedAddress(forwardedKey);
                metrics.proxyJoinDenials.increment();
                return new ProxyGate(ProxyDecision.LIMIT, null, limit);
            }
            session.applyForwardedAddress(forwardedKey);
            metrics.proxyAddressesResolved.increment();
            return new ProxyGate(ProxyDecision.ALLOW, null, limit);
        }
    }

    private Component blockMessage(IpBlockStore.BlockEntry entry) {
        long remainingMs = Math.max(0L, entry.expiresAtMillis() - System.currentTimeMillis());
        String duration = entry.permanent()
                ? messages.raw("duration-permanent")
                : TimeFormat.humanSeconds(Math.max(1L, (remainingMs + 999L) / 1000L));
        return messages.component("ip-banned-kick", "duration", duration, "reason", entry.reason());
    }

    private Component limitMessage(int limit, String forwardedKey) {
        return messages.component("proxy-limit-kick", "limit", Integer.toString(limit),
                "ip", forwardedKey);
    }

    private String resolveForwardedClientKey(SocketAddress peer, InetAddress clientAddress, Settings current) {
        if (!ProxyAddressResolver.isTrustedProxy(peer, current.proxy().trustedProxies())) {
            long now = System.nanoTime();
            long previous = lastProxyWarning.get();
            if (previous == Long.MIN_VALUE || now - previous >= 60_000_000_000L) {
                if (lastProxyWarning.compareAndSet(previous, now)) {
                    plugin.getLogger().warning("AegisPacketShield: ignored a forwarded client address from "
                            + "untrusted proxy peer " + peer + "; add it to proxy.trusted-proxies.");
                }
            }
            return null;
        }
        InetSocketAddress forwarded = clientAddress == null ? null : new InetSocketAddress(clientAddress, 0);
        return ProxyAddressResolver.resolveForwardedKey(peer, forwarded,
                current.connectionGuard().ipv6PrefixLength(), current.proxy(), true);
    }

    private void denyProxyJoin(ConnectionSession session, Player player, Component message) {
        Runnable kickTask = () -> {
            session.beginClosing();
            try {
                if (player.isOnline()) {
                    player.kick(message);
                } else {
                    session.closeNow();
                }
            } catch (RuntimeException failure) {
                session.closeNow();
            }
        };
        if (!ServerScheduling.runForPlayer(plugin, player, kickTask)) {
            session.beginClosing();
            session.closeNow();
        }
    }

    private enum ProxyDecision {
        ALLOW,
        BLOCKED,
        LIMIT
    }

    private record ProxyGate(ProxyDecision decision, IpBlockStore.BlockEntry blockedEntry, int limit) {
    }

    /**
     * Resolves the session attached to a CraftPlayer's Netty channel. This is
     * only called from the main thread (join, reload, commands).
     */
    public ConnectionSession sessionFor(Player player) {
        try {
            Object handle = Reflect.call(player, "getHandle");
            Object packetListener = Reflect.getField(handle, "connection");
            Object connection = Reflect.getField(packetListener, "connection");
            Object channel = Reflect.getField(connection, "channel");
            if (channel instanceof Channel nettyChannel) {
                return nettyChannel.attr(ConnectionSession.ATTRIBUTE).get();
            }
        } catch (RuntimeException e) {
            if (bindingWarned.compareAndSet(false, true)) {
                plugin.getLogger().warning("AegisPacketShield: failed to resolve the player's Netty channel ("
                        + e.getMessage() + "). Packet-guard keeps running, but kicks will close the connection "
                        + "directly. Check server version compatibility.");
            }
        }
        return null;
    }

    /** Rate-limited warning for payload accessor changes after a server update. */
    public void reportInspectionFailure(String packetName, RuntimeException error) {
        long now = System.nanoTime();
        long previous = lastInspectionWarning.get();
        if (previous != Long.MIN_VALUE && now - previous < 60_000_000_000L) {
            return;
        }
        if (lastInspectionWarning.compareAndSet(previous, now)) {
            plugin.getLogger().warning("AegisPacketShield: failed to inspect payload for packet " + packetName
                    + " (" + error.getMessage() + "). Rate limits remain active; "
                    + "check compatibility with this server build.");
        }
    }

    /**
     * Disconnects every session whose guard key matches, used after a manual
     * /aps banip. Player kicks are dispatched to the owning server thread.
     */
    public void evictIp(String ipKey, Component kickMessage) {
        for (ConnectionSession session : sessions) {
            if (!ipKey.equals(session.ipKey()) || !session.beginClosing()) {
                continue;
            }
            UUID playerId = session.playerId();
            if (playerId != null) {
                Player player = Bukkit.getPlayer(playerId);
                if (player != null && player.isOnline()) {
                    boolean scheduled = ServerScheduling.runForPlayer(plugin, player, () -> {
                        try {
                            player.kick(kickMessage);
                        } catch (RuntimeException ignored) {
                            session.closeNow();
                        }
                    });
                    if (scheduled) {
                        continue;
                    }
                }
            }
            session.closeNow();
        }
    }

    /**
     * Stops all protection logic and removes plugin handlers from live channels.
     * Called once during plugin disable.
     */
    public void deactivate() {
        if (!active) {
            return;
        }
        active = false;
        List<ConnectionSession> snapshot = new ArrayList<>(sessions);
        Map<io.netty.channel.EventLoop, List<Channel>> byLoop = new IdentityHashMap<>();
        for (ConnectionSession session : snapshot) {
            Channel channel = session.channel();
            byLoop.computeIfAbsent(channel.eventLoop(), ignored -> new ArrayList<>()).add(channel);
        }
        for (Map.Entry<io.netty.channel.EventLoop, List<Channel>> entry : byLoop.entrySet()) {
            try {
                Future<?> removal = entry.getKey().submit(() -> {
                    for (Channel channel : entry.getValue()) {
                        ChannelPipeline pipeline = channel.pipeline();
                        if (pipeline.get(PRE_DECOMPRESS_HANDLER) != null) {
                            pipeline.remove(PRE_DECOMPRESS_HANDLER);
                        }
                        if (pipeline.get(FRAME_HANDLER) != null) {
                            pipeline.remove(FRAME_HANDLER);
                        }
                        if (pipeline.get(ITEM_DECODE_GUARD) != null) {
                            pipeline.remove(ITEM_DECODE_GUARD);
                        }
                        if (pipeline.get(PACKET_HANDLER) != null) {
                            pipeline.remove(PACKET_HANDLER);
                        }
                    }
                });
                removal.get(1L, TimeUnit.SECONDS);
            } catch (Exception ignored) {
                // Best effort during shutdown; handlers check active=false and pass through.
            }
        }
        sessions.clear();
        for (ConnectionSession session : snapshot) {
            session.channel().attr(ConnectionSession.ATTRIBUTE).set(null);
            session.release();
        }
    }

    public void maintenance() {
        guard.maintenance();
    }

    /** Validates config.yml and messages.yml, then swaps them atomically. */
    public void reloadFromDisk() throws Exception {
        File configFile = new File(plugin.getDataFolder(), "config.yml");
        File messagesFile = new File(plugin.getDataFolder(), "messages.yml");
        org.bukkit.configuration.file.FileConfiguration config;
        try (java.io.Reader reader = java.nio.file.Files.newBufferedReader(
                configFile.toPath(), java.nio.charset.StandardCharsets.UTF_8)) {
            config = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(reader);
        }
        Settings newSettings = Settings.load(config);
        MessageService newMessages = MessageService.load(messagesFile);
        reload(newSettings, newMessages);
    }

    public void shutdown() {
        alerts.close();
        guard.flush();
    }
}
