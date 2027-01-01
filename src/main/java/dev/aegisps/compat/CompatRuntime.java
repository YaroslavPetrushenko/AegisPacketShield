package dev.aegisps.compat;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.User;
import dev.aegisps.AegisPacketShieldPlugin;
import dev.aegisps.antibot.AdaptiveRateController;
import dev.aegisps.antibot.EscalatingBlockPolicy;
import dev.aegisps.antibot.EscalatingBlockStore;
import dev.aegisps.api.AntiBotStatus;
import dev.aegisps.api.BlocklistStatus;
import dev.aegisps.api.BedrockStatus;
import dev.aegisps.api.BuilderStatus;
import dev.aegisps.api.ProxyStatus;
import dev.aegisps.api.ViolationRecord;
import dev.aegisps.config.Settings;
import dev.aegisps.guard.GuardMetrics;
import dev.aegisps.guard.IpBlockStore;
import dev.aegisps.guard.TokenBucket;
import dev.aegisps.guard.ViolationLog;
import dev.aegisps.log.PacketDebugLogger;
import dev.aegisps.proxy.ProxyAddressResolver;
import dev.aegisps.util.IpUtils;
import dev.aegisps.util.ServerScheduling;
import dev.aegisps.util.BedrockDetector;
import dev.aegisps.util.PunishCommands;
import dev.aegisps.util.TimeFormat;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelPipeline;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerLoginEvent;

import java.io.File;
import java.io.Reader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

/**
 * PacketEvents compatibility runtime used on Spigot, Purpur and other
 * Bukkit-based cores, and as the fallback/forced runtime on Paper/Folia.
 * Admission happens on the first inbound handshake packet; after that,
 * PacketEvents supplies version-independent packet names and wrappers.
 */
public final class CompatRuntime {
    static final String COMPRESSION_WATCHER = "aegisps_compat_compression_watch";
    static final String PRE_DECOMPRESS_HANDLER = "aegisps_compat_pre_decompress";
    private static final boolean PAPER_COMPRESSION_EVENTS = detectPaperCompressionEvents();

    private final AegisPacketShieldPlugin plugin;
    private final PacketDebugLogger debugLogger;
    private final Logger logger;
    private final LongSupplier clock = System::nanoTime;
    private final GuardMetrics metrics = new GuardMetrics();
    private final CompatAlertService alerts;
    private final IpBlockStore blocks;
    private final AdaptiveRateController adaptive;
    private final EscalatingBlockPolicy escalation;
    private final ConcurrentHashMap<String, IpState> ipStates = new ConcurrentHashMap<>();
    private final ViolationLog violations = new ViolationLog(ViolationLog.DEFAULT_CAPACITY);
    private final AtomicLong activeConnections = new AtomicLong();
    private final AtomicLong lastCleanupNanos = new AtomicLong(Long.MIN_VALUE);
    private final Set<CompatSession> sessions = ConcurrentHashMap.newKeySet();
    private final Object attackLock = new Object();
    private final ArrayDeque<Long> handshakeOverloads = new ArrayDeque<>();
    private final ArrayDeque<Long> frameOverloads = new ArrayDeque<>();
    private final AtomicLong lastInspectionWarning = new AtomicLong(Long.MIN_VALUE);
    private final AtomicLong lastProxyWarning = new AtomicLong(Long.MIN_VALUE);
    private final Object proxyBindLock = new Object();

    private volatile Settings settings;
    private volatile LegacyMessages messages;
    private volatile long generation;
    private volatile TokenBucket globalHandshakeBucket;
    private volatile TokenBucket globalFrameBucket;
    private volatile long attackUntilNanos = Long.MIN_VALUE;
    private volatile long panicUntilNanos = Long.MIN_VALUE;
    private volatile long lastAttackExtensionNanos = Long.MIN_VALUE;
    private volatile PacketListenerAbstract listener;
    private volatile PacketListenerAbstract sendListener;
    private volatile boolean active = true;

    CompatRuntime(AegisPacketShieldPlugin plugin, Settings settings, LegacyMessages messages,
                  PacketDebugLogger debugLogger) {
        this.plugin = plugin;
        this.settings = settings;
        this.messages = messages;
        this.debugLogger = debugLogger;
        this.logger = plugin.getLogger();
        this.alerts = new CompatAlertService(plugin, () -> this.messages, settings.alerts());
        this.blocks = new IpBlockStore(new File(plugin.getDataFolder(), "blocked-ips.yml"), logger);
        this.blocks.load();
        this.blocks.enforceAutomaticLimit(
                settings.connectionGuard().autoBlock().maxEntries(), System.currentTimeMillis());
        this.blocks.saveIfDirty();
        EscalatingBlockStore escalationStore = new EscalatingBlockStore(
                new File(plugin.getDataFolder(), "block-strikes.yml"), logger);
        this.adaptive = new AdaptiveRateController(settings.antiBot(), clock);
        this.escalation = new EscalatingBlockPolicy(
                settings.antiBot(), System::currentTimeMillis, escalationStore);
        applySettings(settings);
        this.listener = new PacketListenerAbstract(PacketListenerPriority.HIGHEST) {
            @Override
            public void onPacketReceive(PacketReceiveEvent event) {
                handlePacket(event);
            }
        };
        PacketEvents.getAPI().getEventManager().registerListener(listener);
        if (!PAPER_COMPRESSION_EVENTS) {
            this.sendListener = new PacketListenerAbstract(PacketListenerPriority.MONITOR) {
                @Override
                public void onPacketSend(PacketSendEvent event) {
                    if (event.getPacketType() != PacketType.Login.Server.SET_COMPRESSION) {
                        return;
                    }
                    Object rawChannel = event.getChannel();
                    if (rawChannel instanceof Channel channel
                            && !installPreDecompressGuard(channel)) {
                        channel.eventLoop().execute(() -> installPreDecompressGuard(channel));
                    }
                }
            };
            PacketEvents.getAPI().getEventManager().registerListener(sendListener);
        }
    }

    public boolean isActive() {
        return active;
    }

    public Settings settings() {
        return settings;
    }

    public LegacyMessages messages() {
        return messages;
    }

    public GuardMetrics metrics() {
        return metrics;
    }

    public CompatAlertService alerts() {
        return alerts;
    }

    public PacketDebugLogger debugLogger() {
        return debugLogger;
    }

    public IpBlockStore blocks() {
        return blocks;
    }

    public int sessionCount() {
        return sessions.size();
    }

    public int activeConnections() {
        return (int) Math.min(Integer.MAX_VALUE, activeConnections.get());
    }

    public int trackedIpStates() {
        return ipStates.size();
    }

    public long generation() {
        return generation;
    }

    /** Preferred proxy gate before the player enters the world (safe on Folia). */
    public void handleProxyLogin(PlayerLoginEvent event) {
        Settings current = settings;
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
        CompatSession session = sessionFor(event.getPlayer());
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
        IpBlockStore.BlockEntry blockedEntry = blocks.get(forwardedKey, System.currentTimeMillis());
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
            for (CompatSession other : sessions) {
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

    /** Called from PlayerJoinEvent; fallback when login-time session lookup was unavailable. */
    public void bindPlayer(Player player) {
        CompatSession session = sessionFor(player);
        if (session == null) {
            return;
        }
        Settings current = settings;
        session.bind(player, current);
        if (!current.connectionGuard().behindProxy() || !current.proxy().useForwardedAddress()) {
            return;
        }
        if (session.forwardedAddress()) {
            IpBlockStore.BlockEntry lateBlock = blocks.get(session.ipKey(), System.currentTimeMillis());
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

    private ProxyGate checkProxyGate(CompatSession session, String forwardedKey, Settings current) {
        Settings.ConnectionGuardConfig connection = current.connectionGuard();
        int limit = connection.maxConnectionsPerIp();
        synchronized (proxyBindLock) {
            long now = System.currentTimeMillis();
            IpBlockStore.BlockEntry blockedEntry = blocks.get(forwardedKey, now);
            if (blockedEntry != null) {
                session.applyForwardedAddress(forwardedKey);
                metrics.proxyJoinDenials.increment();
                return new ProxyGate(ProxyDecision.BLOCKED, blockedEntry, limit);
            }
            int active = 0;
            boolean whitelisted = connection.whitelist().contains("*")
                    || connection.whitelist().contains(forwardedKey);
            if (limit > 0 && !whitelisted) {
                for (CompatSession other : sessions) {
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

    private String blockMessage(IpBlockStore.BlockEntry entry) {
        long remainingMs = Math.max(0L, entry.expiresAtMillis() - System.currentTimeMillis());
        String duration = entry.permanent()
                ? messages.raw("duration-permanent")
                : TimeFormat.humanSeconds(Math.max(1L, (remainingMs + 999L) / 1000L));
        return messages.component("ip-banned-kick", "duration", duration, "reason", entry.reason());
    }

    private String limitMessage(int limit, String forwardedKey) {
        return messages.component("proxy-limit-kick", "limit", Integer.toString(limit),
                "ip", forwardedKey);
    }

    private String resolveForwardedClientKey(SocketAddress peer, InetAddress clientAddress, Settings current) {
        if (!ProxyAddressResolver.isTrustedProxy(peer, current.proxy().trustedProxies())) {
            long now = System.nanoTime();
            long previous = lastProxyWarning.get();
            if (previous == Long.MIN_VALUE || now - previous >= 60_000_000_000L) {
                if (lastProxyWarning.compareAndSet(previous, now)) {
                    logger.warning("AegisPacketShield: ignored a forwarded client address from "
                            + "untrusted proxy peer " + peer + "; add it to proxy.trusted-proxies.");
                }
            }
            return null;
        }
        InetSocketAddress forwarded = clientAddress == null ? null : new InetSocketAddress(clientAddress, 0);
        return ProxyAddressResolver.resolveForwardedKey(peer, forwarded,
                current.connectionGuard().ipv6PrefixLength(), current.proxy(), true);
    }

    private void denyProxyJoin(CompatSession session, Player player, String message) {
        Runnable kickTask = () -> {
            session.beginClosing();
            try {
                if (player.isOnline()) {
                    player.kickPlayer(message);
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

    public CompatSession sessionFor(Player player) {
        try {
            for (User user : PacketEvents.getAPI().getProtocolManager().getUsers()) {
                UUID uuid = user.getUUID();
                if (uuid != null && uuid.equals(player.getUniqueId())) {
                    Object channel = user.getChannel();
                    if (channel instanceof Channel netty) {
                        CompatSession session = netty.attr(CompatSession.ATTRIBUTE).get();
                        if (session != null) {
                            return session;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
            // fall through to the session scan
        }
        for (CompatSession session : sessions) {
            if (player.getUniqueId().equals(session.playerId())) {
                return session;
            }
        }
        return null;
    }

    public boolean blockIp(String ipKey, long expiresAtMillis, String reason) {
        return blocks.block(ipKey, expiresAtMillis, reason, System.currentTimeMillis());
    }

    public boolean unblockIp(String ipKey) {
        escalation.forget(ipKey);
        return blocks.unblock(ipKey);
    }

    public List<IpBlockStore.BlockEntry> blockedIps() {
        return blocks.list(System.currentTimeMillis());
    }

    public BlocklistStatus blocklistStatus() {
        IpBlockStore.Stats stats = blocks.stats(System.currentTimeMillis());
        return new BlocklistStatus(
                stats.activeEntries(),
                stats.automaticEntries(),
                stats.manualEntries(),
                settings.connectionGuard().autoBlock().maxEntries(),
                stats.automaticEvictions());
    }

    public boolean isBlocked(String ipKey) {
        return blocks.isBlocked(ipKey, System.currentTimeMillis());
    }

    public List<ViolationRecord> recentViolations(int limit) {
        return violations.recent(limit);
    }

    public AntiBotStatus antiBotStatus() {
        Settings current = settings;
        return new AntiBotStatus(current.antiBot().enabled(), adaptive.scale(),
                metrics.adaptiveTightenings.sum(), metrics.escalatedBlocks.sum());
    }

    public BuilderStatus builderStatus() {
        Settings current = settings;
        Settings.BuilderModeConfig builder = current.packetGuard().builderMode();
        int active = 0;
        if (builder.enabled()) {
            long now = System.nanoTime();
            for (CompatSession session : sessions) {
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
        Settings current = settings;
        Settings.BedrockProfileConfig bedrock = current.packetGuard().bedrockProfile();
        int active = 0;
        if (bedrock.enabled()) {
            for (CompatSession session : sessions) {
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
        return escalation.snapshot(System.currentTimeMillis());
    }

    public int trackedStrikeEntries() {
        return escalation.trackedKeys();
    }

    public long strikeEvictions() {
        return escalation.evictions();
    }

    public int clearStrikeHistory() {
        return escalation.clear();
    }

    public boolean clearStrikeHistory(String ipKey) {
        return escalation.forget(ipKey);
    }

    public int maxStrikeEntries() {
        return settings.antiBot().maxStrikeEntries();
    }

    public ProxyStatus proxyStatus() {
        Settings current = settings;
        return new ProxyStatus(
                current.connectionGuard().behindProxy(),
                current.proxy().useForwardedAddress(),
                current.proxy().trustedProxies().size(),
                metrics.proxyAddressesResolved.sum(),
                metrics.proxyJoinDenials.sum());
    }

    public void flushState() {
        blocks.saveIfDirty();
        escalation.flush();
    }

    public void evictIp(String ipKey, String kickMessage) {
        for (CompatSession session : sessions) {
            if (!ipKey.equals(session.ipKey()) || !session.beginClosing()) {
                continue;
            }
            UUID id = session.playerId();
            Player player = id == null ? null : Bukkit.getPlayer(id);
            if (player != null && player.isOnline()) {
                boolean scheduled = ServerScheduling.runForPlayer(plugin, player, () -> {
                    try {
                        player.kickPlayer(kickMessage);
                    } catch (RuntimeException ignored) {
                        session.closeNow();
                    }
                });
                if (scheduled) {
                    continue;
                }
            }
            session.closeNow();
        }
    }

    public void reloadFromDisk() throws Exception {
        File configFile = new File(plugin.getDataFolder(), "config.yml");
        File messagesFile = new File(plugin.getDataFolder(), "messages.yml");
        org.bukkit.configuration.file.FileConfiguration config;
        try (Reader reader = Files.newBufferedReader(configFile.toPath(), StandardCharsets.UTF_8)) {
            config = YamlConfiguration.loadConfiguration(reader);
        }
        Settings newSettings = Settings.load(config);
        LegacyMessages newMessages = LegacyMessages.load(messagesFile);
        messages = newMessages;
        applySettings(newSettings);
        for (Player player : Bukkit.getOnlinePlayers()) {
            CompatSession session = sessionFor(player);
            if (session != null) {
                ServerScheduling.runForPlayer(plugin, player,
                        () -> session.refreshBypass(player, newSettings));
            }
        }
    }

    private void applySettings(Settings newSettings) {
        this.settings = newSettings;
        alerts.configure(newSettings.alerts());
        this.generation = generation + 1L;
        Settings.ConnectionGuardConfig connection = newSettings.connectionGuard();
        Settings.FrameGuardConfig frames = newSettings.frameGuard();
        this.globalHandshakeBucket = new TokenBucket(
                connection.globalHandshakeRate(), connection.globalHandshakeBurst(), clock);
        this.globalFrameBucket = new TokenBucket(
                frames.globalFramesPerSecond(), frames.globalFrameBurst(), clock);
        adaptive.reconfigure(newSettings.antiBot());
        escalation.reconfigure(newSettings.antiBot());
        blocks.enforceAutomaticLimit(connection.autoBlock().maxEntries(), System.currentTimeMillis());
        synchronized (attackLock) {
            handshakeOverloads.clear();
            frameOverloads.clear();
            lastAttackExtensionNanos = Long.MIN_VALUE;
        }
    }

    private void handlePacket(PacketReceiveEvent event) {
        if (!active) {
            return;
        }
        try {
            Object rawChannel = event.getChannel();
            if (!(rawChannel instanceof Channel channel)) {
                return;
            }
            CompatSession session = channel.attr(CompatSession.ATTRIBUTE).get();
            if (session == null) {
                InetSocketAddress remote = null;
                try {
                    remote = event.getSocketAddress();
                } catch (RuntimeException ignored) {
                    // use the Netty address below
                }
                if (remote == null && channel.remoteAddress() instanceof InetSocketAddress inet) {
                    remote = inet;
                }
                session = admit(channel, remote);
                if (session == null) {
                    event.setCancelled(true);
                    channel.close();
                    return;
                }
                channel.attr(CompatSession.ATTRIBUTE).set(session);
                sessions.add(session);
                CompatSession created = session;
                channel.closeFuture().addListener(future -> onSessionClosed(created));
                if (PAPER_COMPRESSION_EVENTS) {
                    installCompressionWatcher(channel);
                }
                if (channel.pipeline().get("decompress") != null) {
                    installPreDecompressGuard(channel);
                }
            }
            if (session.isClosing()) {
                event.setCancelled(true);
                return;
            }

            Settings current = settings;
            Settings.RateViolationConfig rateConfig = current.packetGuard().rateViolation();
            int size = event.getByteBuf() instanceof ByteBuf buffer ? buffer.readableBytes() : 0;
            long now = clock.getAsLong();
            if (current.frameGuard().enabled()) {
                metrics.framesTotal.increment();
                metrics.frameBytesTotal.add(Math.max(0, size));
                double budgetScale = adaptive.scale() * session.bedrockMultiplier(current);
                CompatSession.FrameVerdict verdict = session.tryFrame(size, current, generation, budgetScale);
                switch (verdict) {
                    case TOO_LARGE -> {
                        metrics.frameViolations.increment();
                        metrics.oversizeFrames.increment();
                        failPacket(session, event, "frame-size",
                                "frame size " + size + " B > " + current.frameGuard().maxFrameBytes() + " B",
                                false);
                        return;
                    }
                    case FRAME_RATE -> {
                        metrics.frameViolations.increment();
                        String detail = "frame rate exceeded ("
                                + trim(current.frameGuard().framesPerSecond() * budgetScale) + "/s)";
                        Settings.RateFamilyPolicy policy = rateConfig.familyPolicies().get("frame-rate");
                        if (!shouldKickOnRateViolation(session, rateConfig, "frame-rate", policy)) {
                            event.setCancelled(true);
                            return;
                        }
                        failPacket(session, event, "frame-rate", detail, false,
                                policy == null ? "" : policy.punishCommand());
                        return;
                    }
                    case BYTE_RATE -> {
                        metrics.frameViolations.increment();
                        String detail = "receive speed exceeded ("
                                + trim(current.frameGuard().bytesPerSecond() * budgetScale) + " B/s)";
                        Settings.RateFamilyPolicy policy = rateConfig.familyPolicies().get("frame-bytes");
                        if (!shouldKickOnRateViolation(session, rateConfig, "frame-bytes", policy)) {
                            event.setCancelled(true);
                            return;
                        }
                        failPacket(session, event, "frame-bytes", detail, false,
                                policy == null ? "" : policy.punishCommand());
                        return;
                    }
                    case ALLOW -> {
                        if (!globalFrameBucket.tryAcquire()) {
                            metrics.globalFrameDrops.increment();
                            recordOverload(false, now);
                            event.setCancelled(true);
                            return;
                        }
                    }
                }
            }

            if (current.packetGuard().enabled() && session.isDebugging() && session.takeDebugSlot()) {
                debugLogger.log(session.playerName(), session.ipKey(), event.getPacketName(), "bytes=" + size);
            }
            if (!current.packetGuard().enabled() || session.bypassed()) {
                return;
            }
            if (event.getConnectionState() != ConnectionState.PLAY) {
                return;
            }
            metrics.packetsTotal.increment();
            Settings.ItemGuardConfig itemGuard = current.packetGuard().itemGuard();
            if (itemGuard.enabled()) {
                String itemKind = switch (event.getPacketName()) {
                    case "CLICK_WINDOW" -> "container-click";
                    case "CREATIVE_INVENTORY_ACTION" -> "creative-slot";
                    default -> null;
                };
                if (itemKind != null) {
                    boolean denied = itemGuard.decodingPolicy() == Settings.ItemDecodePolicy.ALL
                            || (itemGuard.decodingPolicy() == Settings.ItemDecodePolicy.CREATIVE
                            && "creative-slot".equals(itemKind));
                    if (denied) {
                        metrics.itemViolations.increment();
                        metrics.itemDecodeDenials.increment();
                        failPacket(session, event, "item-decode-policy",
                                "item decoding denied by "
                                        + itemGuard.decodingPolicy().name().toLowerCase(Locale.ROOT)
                                        + " policy for " + itemKind,
                                true);
                        return;
                    }
                    if (size > itemGuard.maxItemPacketBytes()) {
                        metrics.itemViolations.increment();
                        failPacket(session, event, "item-packet-bytes",
                                itemKind + " packet " + size + " B > "
                                        + itemGuard.maxItemPacketBytes() + " B",
                                true);
                        return;
                    }
                }
            }
            CompatSession.Budgets budgets = session.budgets(current, generation);
            double budgetScale = adaptive.scale() * session.bedrockMultiplier(current);
            budgets.applyAdaptiveScale(current, budgetScale);
            Settings.RateFamilyPolicy totalPolicy = rateConfig.familyPolicies().get("total");
            if ((totalPolicy == null || totalPolicy.enabled()) && !budgets.packets.tryAcquire()) {
                metrics.packetRateViolations.increment();
                String detail = "total packet limit exceeded ("
                        + trim(current.packetGuard().total().rate() * budgetScale) + "/s)";
                if (!shouldKickOnRateViolation(session, rateConfig, "total", totalPolicy)) {
                    event.setCancelled(true);
                    return;
                }
                failPacket(session, event, "packet-rate-total", detail, true,
                        totalPolicy == null ? "" : totalPolicy.punishCommand());
                return;
            }
            Settings.BuilderModeConfig builder = current.packetGuard().builderMode();
            boolean placement = builder.enabled()
                    && "PLAYER_BLOCK_PLACEMENT".equals(event.getPacketName());
            boolean builderActive = false;
            if (placement) {
                long builderNow = System.nanoTime();
                if (session.recordBuilderPlacement(current, builderNow)) {
                    alerts.alert("builder", "alert-builder",
                            "player", session.playerName(),
                            "ip", session.ipKey(),
                            "seconds", Integer.toString(builder.idleSeconds()));
                }
                builderActive = session.builderActive(current, builderNow);
            }

            String limitKey = CompatPacketRules.rateLimitKey(event.getPacketName());
            if (limitKey != null) {
                boolean builderLimit = placement && builderActive && "use-item".equals(limitKey);
                String policyFamily = builderLimit ? "use-item" : limitKey;
                Settings.RateFamilyPolicy policy = rateConfig.familyPolicies().get(policyFamily);
                TokenBucket bucket = builderLimit
                        ? budgets.builderPlaces
                        : budgets.limits.get(limitKey);
                if ((policy == null || policy.enabled())
                        && bucket != null && !bucket.tryAcquire()) {
                    metrics.packetRateViolations.increment();
                    Settings.BucketSpec spec = current.packetGuard().rateLimits().get(limitKey);
                    double effectiveScale = builderLimit
                            ? budgetScale * builder.rateMultiplier()
                            : budgetScale;
                    String effectiveKey = builderLimit ? "builder-place" : limitKey;
                    String detail = effectiveKey + " limit exceeded ("
                            + trim(spec.rate() * effectiveScale) + "/s, burst "
                            + trim(Math.max(1.0, spec.burst() * effectiveScale)) + ")";
                    if (!shouldKickOnRateViolation(session, rateConfig, policyFamily, policy)) {
                        event.setCancelled(true);
                        return;
                    }
                    failPacket(session, event, "packet-rate:" + effectiveKey, detail, true,
                            policy == null ? "" : policy.punishCommand());
                    return;
                }
            }
            CompatPacketRules.Violation violation;
            try {
                violation = CompatPacketRules.validate(event, current);
            } catch (Throwable failure) {
                reportInspectionFailure(event.getPacketName(), failure);
                violation = null;
            }
            if (violation != null) {
                metrics.payloadViolations.increment();
                if (violation.check().startsWith("item-")) {
                    metrics.itemViolations.increment();
                }
                failPacket(session, event, violation.check(), violation.detail(), true);
            }
        } catch (Throwable failure) {
            reportInspectionFailure(String.valueOf(event.getPacketName()), failure);
        }
    }

    private void failPacket(CompatSession session, PacketReceiveEvent event, String check, String detail,
                            boolean kick) {
        failPacket(session, event, check, detail, kick, "");
    }

    private void failPacket(CompatSession session, PacketReceiveEvent event, String check, String detail,
                            boolean kick, String punishCommand) {
        event.setCancelled(true);
        if (session.beginClosing()) {
            handleViolation(session, check, detail, kick);
            runPunishCommand(session, check, punishCommand);
        }
    }

    private boolean shouldKickOnRateViolation(
            CompatSession session,
            Settings.RateViolationConfig config,
            String family,
            Settings.RateFamilyPolicy policy
    ) {
        if (policy == null) {
            return true;
        }
        return session.recordRateViolation(
                family, policy, config.enabled(), System.nanoTime()).kick();
    }

    private void handleViolation(CompatSession session, String check, String detail, boolean kick) {
        if (!active) {
            session.closeNow();
            return;
        }
        violations.add(new ViolationRecord(Instant.now(), session.playerName(), session.ipKey(), check, detail));
        Settings current = settings;
        Settings.ConnectionGuardConfig connection = current.connectionGuard();
        boolean clientWhitelisted = connection.whitelist().contains("*")
                || connection.whitelist().contains(session.ipKey());
        boolean autoBlockEligible = session.tracked()
                || (session.forwardedAddress() && !clientWhitelisted);
        if (autoBlockEligible && connection.autoBlock().enabled()
                && connection.autoBlock().blockOnPacketViolation()) {
            autoBlockIp(session.ipKey(), "packet exploit: " + check,
                    current.connectionGuard().autoBlock().durationSeconds());
        }
        alerts.alert("packet", "alert-packet",
                "player", session.playerName(), "ip", session.ipKey(), "check", check, "detail", detail);
        if (!kick) {
            session.closeNow();
            return;
        }
        UUID id = session.playerId();
        if (id == null) {
            session.closeNow();
            return;
        }
        Player player = Bukkit.getPlayer(id);
        if (player == null) {
            session.closeNow();
            return;
        }
        Runnable kickTask = () -> {
            if (!active) {
                session.closeNow();
                return;
            }
            Player onlinePlayer = Bukkit.getPlayer(id);
            if (onlinePlayer != null && onlinePlayer.isOnline()) {
                try {
                    onlinePlayer.kickPlayer(messages.component("kick", "check", check, "detail", detail));
                } catch (RuntimeException failure) {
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

    private void runPunishCommand(CompatSession session, String check, String template) {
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

    private void reportInspectionFailure(String packetName, Throwable failure) {
        long now = System.nanoTime();
        long previous = lastInspectionWarning.get();
        if (previous != Long.MIN_VALUE && now - previous < 60_000_000_000L) {
            return;
        }
        if (lastInspectionWarning.compareAndSet(previous, now)) {
            logger.warning("AegisPacketShield: failed to inspect packet " + packetName + " ("
                    + failure.getMessage() + "). Rate limits remain active; the packet was passed through. "
                    + "Check PacketEvents compatibility for this server version.");
        }
    }

    private CompatSession admit(Channel channel, InetSocketAddress remote) {
        Settings current = settings;
        Settings.ConnectionGuardConfig config = current.connectionGuard();
        String ipKey = remote == null ? null : IpUtils.bucketKey(remote, config.ipv6PrefixLength());
        long now = clock.getAsLong();
        if (!config.enabled() || config.behindProxy() || ipKey == null) {
            metrics.connectionsAccepted.increment();
            return new CompatSession(channel, ipKey == null ? "unknown" : ipKey, null, this, false);
        }
        long nowMillis = System.currentTimeMillis();
        if (blocks.isBlocked(ipKey, nowMillis)) {
            reject(metrics.rejectedBlockedIp);
            return null;
        }
        if (config.whitelist().contains("*") || config.whitelist().contains(ipKey)) {
            metrics.connectionsAccepted.increment();
            return new CompatSession(channel, ipKey, null, this, false);
        }
        if (now < panicUntilNanos) {
            reject(metrics.rejectedAttack);
            return null;
        }
        Settings.AttackMode attack = current.attackMode();
        if (attack.enabled() && attack.rejectNewConnections() && now < attackUntilNanos) {
            reject(metrics.rejectedAttack);
            return null;
        }
        if (config.maxConnections() > 0 && activeConnections.get() >= config.maxConnections()) {
            reject(metrics.rejectedCapacity);
            return null;
        }
        IpState state = ipState(ipKey, config, now);
        if (state == null) {
            reject(metrics.rejectedCapacity);
            return null;
        }
        SlotResult slot = state.tryAcquire(config, generation, now, adaptive.scale());
        if (slot != SlotResult.ACQUIRED) {
            reject(metrics.rejectedRateLimit);
            if (state.recordViolation(config, now) && config.autoBlock().enabled()) {
                autoBlockIp(ipKey, "connection limit exceeded", config.autoBlock().durationSeconds());
            }
            return null;
        }
        if (!globalHandshakeBucket.tryAcquire()) {
            state.releaseSlot();
            reject(metrics.rejectedAttack);
            recordOverload(true, now);
            return null;
        }
        long total = activeConnections.incrementAndGet();
        if (config.maxConnections() > 0 && total > config.maxConnections()) {
            activeConnections.decrementAndGet();
            state.releaseSlot();
            reject(metrics.rejectedCapacity);
            return null;
        }
        metrics.connectionsAccepted.increment();
        return new CompatSession(channel, ipKey, state, this, true);
    }

    private void reject(java.util.concurrent.atomic.LongAdder counter) {
        metrics.connectionsRejected.increment();
        counter.increment();
    }

    void releaseSession(CompatSession session) {
        if (session.tracked() && session.state() != null) {
            session.state().releaseSlot();
            activeConnections.decrementAndGet();
        }
    }

    private void onSessionClosed(CompatSession session) {
        sessions.remove(session);
        session.channel().attr(CompatSession.ATTRIBUTE).set(null);
        session.release();
    }

    private IpState ipState(String ipKey, Settings.ConnectionGuardConfig config, long now) {
        IpState existing = ipStates.get(ipKey);
        if (existing != null) {
            return existing;
        }
        if (ipStates.size() >= config.maxTrackedIps()) {
            long previous = lastCleanupNanos.get();
            if (previous == Long.MIN_VALUE || now - previous >= 1_000_000_000L) {
                if (lastCleanupNanos.compareAndSet(previous, now)) {
                    long retention = Math.max(30L, config.autoBlock().windowSeconds() * 2L) * 1_000_000_000L;
                    ipStates.entrySet().removeIf(entry -> entry.getValue().isIdle(now, retention));
                }
            }
            if (ipStates.size() >= config.maxTrackedIps()) {
                return null;
            }
        }
        IpState fresh = new IpState(clock);
        IpState raced = ipStates.putIfAbsent(ipKey, fresh);
        return raced != null ? raced : fresh;
    }

    private void autoBlockIp(String ipKey, String reason, long durationSeconds) {
        long nowMillis = System.currentTimeMillis();
        if (blocks.isBlocked(ipKey, nowMillis)) {
            return;
        }
        long effectiveSeconds = escalation.durationSeconds(ipKey, durationSeconds);
        long expiresAt = effectiveSeconds > 0L ? nowMillis + effectiveSeconds * 1000L : 0L;
        boolean newlyBlocked = blocks.block(ipKey, expiresAt, reason, nowMillis, true);
        if (newlyBlocked) {
            blocks.enforceAutomaticLimit(settings.connectionGuard().autoBlock().maxEntries(), nowMillis);
            metrics.autoBlocks.increment();
            if (effectiveSeconds > durationSeconds) {
                metrics.escalatedBlocks.increment();
            }
            alerts.alert("ip-ban", "alert-ipban",
                    "ip", ipKey, "reason", reason,
                    "duration", effectiveSeconds > 0L ? TimeFormat.humanSeconds(effectiveSeconds) : "permanent");
        }
    }

    private void recordOverload(boolean handshake, long now) {
        if (adaptive.recordOverload(handshake)) {
            metrics.adaptiveTightenings.increment();
            Settings currentSettings = settings;
            Settings.AntiBotConfig bot = currentSettings.antiBot();
            alerts.alert("adaptive", "alert-adaptive",
                    "scale", Integer.toString((int) Math.round(bot.minRateScale() * 100.0)),
                    "recovery", Integer.toString(bot.recoverySeconds()));
        }
        if (!settings.attackMode().enabled()) {
            return;
        }
        synchronized (attackLock) {
            Settings current = settings;
            Settings.AttackMode mode = current.attackMode();
            if (!mode.enabled()) {
                return;
            }
            long windowNanos = mode.windowSeconds() * 1_000_000_000L;
            pruneQueue(handshakeOverloads, now, windowNanos);
            pruneQueue(frameOverloads, now, windowNanos);
            ArrayDeque<Long> queue = handshake ? handshakeOverloads : frameOverloads;
            int threshold = handshake ? mode.activationThreshold() : mode.frameDropThreshold();
            queue.addLast(now);
            long cap = Math.max(16L, threshold * 2L);
            while (queue.size() > cap) {
                queue.removeFirst();
            }
            if (now >= attackUntilNanos) {
                boolean handshakeTriggered = handshakeOverloads.size() >= mode.activationThreshold();
                boolean frameTriggered = frameOverloads.size() >= mode.frameDropThreshold();
                if (handshakeTriggered || frameTriggered) {
                    attackUntilNanos = now + mode.durationSeconds() * 1_000_000_000L;
                    lastAttackExtensionNanos = now;
                    metrics.attackStarts.increment();
                    String reason = frameTriggered ? "global frame limit" : "global connection limit";
                    alerts.alert("attack", "alert-attack",
                            "reason", reason, "duration", Integer.toString(mode.durationSeconds()));
                }
            } else if (lastAttackExtensionNanos == Long.MIN_VALUE
                    || now - lastAttackExtensionNanos >= 1_000_000_000L) {
                attackUntilNanos = Math.max(attackUntilNanos, now + mode.durationSeconds() * 1_000_000_000L);
                lastAttackExtensionNanos = now;
            }
        }
    }

    private static void pruneQueue(ArrayDeque<Long> queue, long now, long windowNanos) {
        while (!queue.isEmpty() && now - queue.peekFirst() > windowNanos) {
            queue.removeFirst();
        }
    }

    public boolean isUnderAttack() {
        return settings.attackMode().enabled() && clock.getAsLong() < attackUntilNanos;
    }

    public long attackRemainingSeconds() {
        long now = clock.getAsLong();
        return isUnderAttack() ? Math.max(0L, (attackUntilNanos - now + 999_999_999L) / 1_000_000_000L) : 0L;
    }

    public boolean isPanicActive() {
        return clock.getAsLong() < panicUntilNanos;
    }

    public long panicRemainingSeconds() {
        long now = clock.getAsLong();
        return now < panicUntilNanos ? Math.max(0L, (panicUntilNanos - now + 999_999_999L) / 1_000_000_000L) : 0L;
    }

    public void startPanic(int seconds) {
        panicUntilNanos = clock.getAsLong() + seconds * 1_000_000_000L;
    }

    public void stopPanic() {
        panicUntilNanos = Long.MIN_VALUE;
    }

    public void resetAttackMode() {
        synchronized (attackLock) {
            attackUntilNanos = Long.MIN_VALUE;
            lastAttackExtensionNanos = Long.MIN_VALUE;
            handshakeOverloads.clear();
            frameOverloads.clear();
        }
        adaptive.reset();
    }

    public void maintenance() {
        long now = clock.getAsLong();
        Settings.ConnectionGuardConfig config = settings.connectionGuard();
        long retention = Math.max(300L, config.autoBlock().windowSeconds() * 4L) * 1_000_000_000L;
        ipStates.entrySet().removeIf(entry -> entry.getValue().isIdle(now, retention));
        long nowMillis = System.currentTimeMillis();
        escalation.maintenance(nowMillis);
        blocks.enforceAutomaticLimit(config.autoBlock().maxEntries(), nowMillis);
        blocks.saveIfDirty();
    }

    private static boolean detectPaperCompressionEvents() {
        try {
            Class.forName("io.papermc.paper.network.ConnectionEvent");
            return true;
        } catch (ClassNotFoundException | LinkageError ignored) {
            return false;
        }
    }

    private void installCompressionWatcher(Channel channel) {
        if (!channel.isOpen()) {
            return;
        }
        try {
            ChannelPipeline pipeline = channel.pipeline();
            if (pipeline.get(COMPRESSION_WATCHER) == null) {
                pipeline.addLast(COMPRESSION_WATCHER, new CompatCompressionWatcher(this));
            }
        } catch (RuntimeException ignored) {
            // Channel closed during login; no pre-zlib guard is needed for a dead connection.
        }
    }

    void onCompressionEvent(Channel channel, String event) {
        if (!active) {
            return;
        }
        if ("COMPRESSION_THRESHOLD_SET".equals(event)) {
            if (!installPreDecompressGuard(channel) && channel.isOpen()) {
                channel.eventLoop().execute(() -> installPreDecompressGuard(channel));
            }
        } else if ("COMPRESSION_DISABLED".equals(event)) {
            try {
                ChannelPipeline pipeline = channel.pipeline();
                if (pipeline.get(PRE_DECOMPRESS_HANDLER) != null) {
                    pipeline.remove(PRE_DECOMPRESS_HANDLER);
                }
            } catch (RuntimeException ignored) {
                // Channel is closing.
            }
        }
    }

    private boolean installPreDecompressGuard(Channel channel) {
        if (!active || !channel.isOpen()) {
            return false;
        }
        try {
            ChannelPipeline pipeline = channel.pipeline();
            if (pipeline.get("decompress") == null) {
                return false;
            }
            if (pipeline.get(PRE_DECOMPRESS_HANDLER) != null) {
                return true;
            }
            if (channel.attr(CompatSession.ATTRIBUTE).get() == null) {
                return false;
            }
            pipeline.addBefore("decompress", PRE_DECOMPRESS_HANDLER,
                    new CompatPreDecompressGuard(channel, this));
            return true;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    void handlePreDecompressViolation(CompatSession session, String check, String detail) {
        if (!active) {
            session.closeNow();
            return;
        }
        metrics.frameViolations.increment();
        if (!"compression-header".equals(check)) {
            metrics.oversizeFrames.increment();
        }
        if (session.beginClosing()) {
            handleViolation(session, check, detail, false);
        }
    }

    public void deactivate() {
        if (!active) {
            return;
        }
        active = false;
        try {
            if (listener != null) {
                PacketEvents.getAPI().getEventManager().unregisterListener(listener);
            }
        } catch (Throwable ignored) {
            // PacketEvents may already be shutting down
        }
        listener = null;
        try {
            if (sendListener != null) {
                PacketEvents.getAPI().getEventManager().unregisterListener(sendListener);
            }
        } catch (Throwable ignored) {
            // PacketEvents may already be shutting down
        }
        sendListener = null;
        for (CompatSession session : sessions) {
            Channel channel = session.channel();
            try {
                channel.eventLoop().execute(() -> {
                    ChannelPipeline pipeline = channel.pipeline();
                    if (pipeline.get(PRE_DECOMPRESS_HANDLER) != null) {
                        pipeline.remove(PRE_DECOMPRESS_HANDLER);
                    }
                    if (pipeline.get(COMPRESSION_WATCHER) != null) {
                        pipeline.remove(COMPRESSION_WATCHER);
                    }
                });
            } catch (RuntimeException ignored) {
                // Channel is already closed.
            }
        }
    }

    public void shutdown() {
        alerts.close();
        blocks.saveIfDirty();
        escalation.flush();
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
    }

    enum SlotResult {
        ACQUIRED,
        MAX_CONNECTIONS,
        RATE_LIMITED
    }

    static final class IpState {
        private final LongSupplier clock;
        private int active;
        private long lastSeenNanos = Long.MIN_VALUE;
        private TokenBucket handshakeBucket;
        private long bucketGeneration = Long.MIN_VALUE;
        private double appliedRateScale = Double.NaN;
        private int violations;
        private long violationWindowStartNanos = Long.MIN_VALUE;

        IpState(LongSupplier clock) {
            this.clock = clock;
        }

        synchronized SlotResult tryAcquire(Settings.ConnectionGuardConfig config, long generation, long now,
                                           double rateScale) {
            lastSeenNanos = now;
            if (handshakeBucket == null || bucketGeneration != generation) {
                handshakeBucket = new TokenBucket(
                        config.handshakeRatePerIp() * rateScale,
                        Math.max(1.0, config.handshakeBurstPerIp() * rateScale), clock);
                bucketGeneration = generation;
                appliedRateScale = rateScale;
            } else if (rateScale != appliedRateScale) {
                handshakeBucket.reconfigure(
                        config.handshakeRatePerIp() * rateScale,
                        Math.max(1.0, config.handshakeBurstPerIp() * rateScale));
                appliedRateScale = rateScale;
            }
            if (config.maxConnectionsPerIp() > 0 && active >= config.maxConnectionsPerIp()) {
                return SlotResult.MAX_CONNECTIONS;
            }
            if (!handshakeBucket.tryAcquire()) {
                return SlotResult.RATE_LIMITED;
            }
            active++;
            return SlotResult.ACQUIRED;
        }

        synchronized void releaseSlot() {
            if (active > 0) {
                active--;
            }
        }

        synchronized boolean recordViolation(Settings.ConnectionGuardConfig config, long now) {
            long windowNanos = config.autoBlock().windowSeconds() * 1_000_000_000L;
            if (violationWindowStartNanos == Long.MIN_VALUE || now - violationWindowStartNanos > windowNanos) {
                violationWindowStartNanos = now;
                violations = 0;
            }
            violations++;
            if (violations >= config.autoBlock().violations()) {
                violations = 0;
                violationWindowStartNanos = now;
                return true;
            }
            return false;
        }

        synchronized boolean isIdle(long now, long retentionNanos) {
            return active == 0 && (lastSeenNanos == Long.MIN_VALUE || now - lastSeenNanos > retentionNanos);
        }
    }
}
