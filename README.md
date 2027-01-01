# AegisPacketShield

[![Build](https://github.com/YaroslavPetrushenko/AegisPacketShield/actions/workflows/build.yml/badge.svg)](https://github.com/YaroslavPetrushenko/AegisPacketShield/actions/workflows/build.yml)
[![Modrinth](https://img.shields.io/modrinth/v/aegis-packet-shield?label=modrinth&logo=modrinth)](https://modrinth.com/plugin/aegis-packet-shield)
[![Downloads](https://img.shields.io/modrinth/dt/aegis-packet-shield?label=downloads&logo=modrinth)](https://modrinth.com/plugin/aegis-packet-shield)
[![License: All Rights Reserved](https://img.shields.io/badge/license-All%20Rights%20Reserved-red)](LICENSE)

![AegisPacketShield banner](assets/banner.png)

**Application-layer anti-DDoS and packet-exploit protection for Minecraft 1.21.x and 26.x on Paper, Purpur, Folia, Spigot, Bukkit-based servers and Arclight NeoForge hybrid servers.**

AegisPacketShield rejects abusive connections, rate-limits packets, validates payloads and keeps a persistent IP blocklist. Both runtimes enforce pre-zlib frame caps. **Paper and Folia** use the zero-dependency native Netty runtime; **Spigot, Purpur, Bukkit-based servers and Arclight NeoForge hybrid** use the PacketEvents compatibility runtime — install the free [PacketEvents](https://modrinth.com/plugin/packetevents) plugin once. Paper/Folia can also use compatibility mode with `runtime-mode: packetevents` or fall back to it when PacketEvents is installed.

An **adaptive anti-bot** layer reacts to global-bucket pressure by tightening per-IP handshake and per-session frame/byte/packet budgets, then recovers after calm; repeat auto-blocks for the same IP escalate up to a configurable cap.

**Proxy-aware client identity** lets servers behind Velocity or BungeeCord use the server-forwarded real client IP for blocklists, per-IP session limits, packet auto-blocks and eviction instead of treating every player as the proxy address.

It is an independent, modern alternative to classic packet guards such as LPX AntiPacketExploit; it is not a fork or copy of LPX.

## Two runtimes, one plugin

| | Native runtime | PacketEvents compatibility runtime |
|---|---|---|
| Server | Paper/Folia 1.21.x and 26.x (native tested on 1.21.1, 1.21.4, 1.21.8, 1.21.11, 26.1.2 and Paper 26.2–26.4.1 / Folia 26.2–26.3) | Spigot, Purpur, Bukkit-based servers and Arclight NeoForge hybrid on 1.21.x/26.x; optional fallback for Paper/Folia |
| Extra plugin | None | [PacketEvents](https://modrinth.com/plugin/packetevents) 2.15.1+ |
| How selected | `runtime-mode: auto` on Paper/Folia, or `native` | `runtime-mode: auto` on other cores, native fallback, or `packetevents` |
| Connection admission | Before Minecraft creates a decoder/player object | On the first inbound handshake packet, before login/authentication |
| Packet size/rate limits | Pre-zlib compressed/declared-size guard, then frame guard before packet decoding | Pre-zlib compressed/declared-size guard, then per-packet size/rate guard via PacketEvents events |
| Packet rate + payload checks | 34 packet families + field validation via Paper/Folia internals | Same 34 families + field validation via version-independent PacketEvents wrappers |
| IP blocklist, whitelist, auto-block, adaptive anti-bot, proxy-aware real client IPs, attack mode, panic | Yes | Yes |
| Fail-closed startup | Yes | Yes |

`runtime-mode` in `config.yml`:

```yaml
# auto         - native runtime on Paper/Folia 1.21.x/26.x, PacketEvents runtime elsewhere
# native       - force the native runtime (Paper/Folia; refuses unsupported servers)
# packetevents - force the compatibility runtime (PacketEvents plugin required)
runtime-mode: auto
```

If native mode cannot install its hook on Paper/Folia, `auto` falls back to the PacketEvents runtime when PacketEvents is installed; otherwise the plugin disables itself with an explanatory error. Spigot, Purpur and Bukkit-based cores always use the compatibility runtime.

## Features

- **Connection guard:** per-IP and global handshake buckets, per-IP/global concurrent limits, IPv6 `/64` grouping, persistent blocklist/whitelist, automatic temporary IP blocks with a separate cap that never evicts manual blocks, overload-triggered attack mode and manual panic mode.
- **Adaptive anti-bot:** global-bucket pressure tightens per-IP handshake budgets and every session's frame, byte, total-packet and packet-family budgets in 5% steps down to `min-rate-scale`, then recovers linearly after `recovery-seconds` of calm. Repeat auto-blocks for the same IP guard key escalate by `escalation-multiplier` up to `max-block-seconds`; strike history is persisted in `block-strikes.yml` across restarts, bounded by `max-strike-entries`, and manual unban forgets it.
- **Proxy forwarding:** behind Velocity (modern or legacy forwarding) or BungeeCord, the plugin resolves the server-forwarded client address for logged-in players and uses it as the IP guard key for the blocklist, per-IP session limit, packet auto-blocks, eviction, alerts and debug logs. Optional `proxy.trusted-proxies` IP/CIDR allowlist restricts which TCP peers may supply forwarded addresses. Pre-login admission, handshake limits, attack mode and panic remain on the proxy/host.
- **Frame/packet-size guard:** both runtimes enforce compressed and declared decompressed size caps before zlib, then enforce decompressed frame size, per-connection frame/packet rate and byte rate plus a server-wide budget. Native mode does the second stage before packet decoding; compatibility mode (Spigot/Purpur/Bukkit and fallback) does it through PacketEvents events.
- **Rate Violation Level (VL):** each rate family has an independent episode-gated VL. Excess packets/frames are dropped, the family VL rises by its `weight` (with a `min-vl` floor) at most once per `episode-seconds` regardless of burst size, decays per `decay-seconds`, and kicks at `max-vl`. Defaults inherit global `kick-at` (5) with `action: drop`, `weight: 1`, `min-vl: 1`, episode 1 s, decay 30 s and no punish command; `family-policies` can override enabled/action (`drop` or `kick`), weights, thresholds, timing and a `punish-command`. Dropping is the protection and the kick threshold is session hygiene. Payload, command, oversized-frame and malformed pre-zlib violations still kick immediately; `violation-level.enabled: false` restores immediate rate kicks for enabled policies.
- **Packet guard:** 34 configurable packet-family limits and payload validation for chat, commands, tab-complete, custom payloads, client brand, container clicks, books, signs, command blocks, structure/jigsaw, recipe/cookie fields and more.
- **Item/NBT decode guard (G1):** a pre-decode raw item-packet byte cap and optional decode policy run after decompression and before the native packet decoder (or before PacketEvents wrapper construction), followed by recursive item/component/NBT budgets: item depth/count, component count, NBT depth/elements, list/array size and profile properties/bytes. The default `structural` policy rejects over-budget packets without stripping or rewriting legitimate items; opt-in `creative`/`all` policies deny item packets before decoding and document their ghosting trade-offs.
- **Command and tab-completion rules:** editable anchored slash-command prefixes (`command-denied`) and literal tab-completion prefixes/substrings (`command-suggestion-denied`). Input is case-insensitive; commands have whitespace collapsed and a leading slash normalized, while tab trailing spaces remain significant. Rules are checked after field-length limits, kick on a match, are bypassed by `aegisps.bypass` / `bypass-players`, and record only the matched rule — never the player's command text.
- **Builder/printer mode:** explicitly grant `aegisps.builder`, or let auto-detection activate after `place-threshold` block-placement packets within `window-seconds`; while active the per-session `use-item` bucket is multiplied by `rate-multiplier` (default 4.0) for `idle-seconds` after the last placement. Total-packet, frame, byte, payload and command limits stay active. Automatic activation emits a `builder` alert; `/aps status` and `api.builderStatus()` expose active session counts.
- **Bedrock profile:** detected Floodgate players and an explicit `players` name list receive a per-session frame/byte/total/family rate multiplier (default 2.0, range 1.0–5.0). The Floodgate API is optional and loaded by reflection; payload, command and hard size limits are unchanged, and pre-login/IP admission is not scaled. `/aps status` and `api.bedrockStatus()` show Floodgate availability and active profiled sessions.
- **Operations:** `/aps status`, `/aps gui`, `/aps reload`, `/aps alerts`, `/aps alerts history`, `/aps banip`, `/aps unbanip`, `/aps listips`, `/aps strikes`, `/aps violations`, `/aps why`, `/aps debug`, `/aps panic`; a read-only history/blocklist GUI, paginated violation and alert history, per-IP diagnostics, rate-limited staff alerts and a content-free debug log.
- **Persisted alert journal and webhook:** delivered security alerts are written to bounded, retained `alerts-history.log` (default 14 days / 5000 entries) and can be listed with `/aps alerts history [page]`. An optional Discord-compatible `alerts.webhook-url` mirrors each delivered alert asynchronously through a 64-item bounded queue with three limited attempts and no URL logging.
- **Developer API:** a public `AegisPacketShieldApi` service with live counters, recent violations, blocklist access and composition summaries, active strike-history summaries and block/unblock control; available from both runtimes with async/Folia-safe methods.
- **Fail-closed:** invalid config, failed native hook, or missing PacketEvents on a compatibility server disables the plugin with a clear log message instead of leaving the server silently unprotected.
- **No bundled runtime dependencies:** the same jar stays small; PacketEvents is used as a separate plugin when needed.

## Compatibility matrix

| Server core | 1.21.1 | 1.21.4 | 1.21.8 | 1.21.11 | 26.1.2 | Runtime |
|---|---|---|---|---|---|---|
| Paper | ✅ tested | ✅ tested | ✅ tested | ✅ tested | ✅ tested | Native Netty on all listed versions; no PacketEvents needed |
| Spigot | ✅ tested | not in automated matrix | not in automated matrix | ✅ tested | ✅ tested | PacketEvents |
| Arclight NeoForge hybrid | ✅ tested (11/11 smoke, real NeoForge client) | not tested | not tested | not tested | not tested | PacketEvents; install PacketEvents 2.15.1+; auto mode selects `packetevents-compat` |
| Folia | not tested | not tested | not tested | ✅ tested | ✅ tested | Native Netty on tested versions; PacketEvents fallback |
| Purpur | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | PacketEvents; not individually in the automated matrix |
| Bukkit-based forks | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | PacketEvents; not individually in the automated matrix |

Historical 2.0.0 compatibility smoke coverage: startup, lifecycle, in-game join, payload violation kick, handshake-flood auto-block, `/aps unbanip`, `/aps status`, `/aps reload` on Paper 1.21.1 native (**11/11**), Paper 1.21.1 PacketEvents (**12/12**), Paper 1.21.4/1.21.8/1.21.11 (**12/12** each), Paper 26.1.2 with Java 25 (**12/12**), Spigot 1.21.1/1.21.11 (**12/12** each) and Spigot 26.1.2 with Java 25 (**12/12**). The dedicated PacketEvents payload suite passed **10/10** on Paper 1.21.11, Paper 26.1.2, Spigot 1.21.11 and Spigot 26.1.2.

### Arclight NeoForge hybrid (Bukkit/Spigot API + NeoForge)

Arclight **NeoForge 1.21.1-1.0.1** (`arclight-1.21.1-1.0.1-8ec9529`, NeoForge 21.1.192) is a supported hybrid core through the PacketEvents compatibility runtime. Install Java 21, [PacketEvents 2.15.1+](https://modrinth.com/plugin/packetevents) and `AegisPacketShield-2.31.0.jar`. Leave `runtime-mode: auto` (or set `packetevents`): Aegis selects `packetevents-compat` because Arclight is not Paper/Folia; do not force `native` on this core. Use a compatible NeoForge client.

The 2.31.0 jar passed **11/11** Arclight smoke checks on a fresh instance with Create 6.0.6 loaded and third-party Bukkit plugins removed: Arclight/NeoForge banner and mod load; PacketEvents 2.15.1 enabled; Aegis initialized in `packetevents-compat` (not native) mode; `aps status` returned the `Item guard: enabled | Policy: structural` line; a real NeoForge client (`CreateAeronautical`, offline test account) joined and reached `joined the game`; Aegis bound the session (`Online: 1 | Active sessions: 1`); PacketEvents inspected play packets on the hybrid pipeline (28 → 31 packets, zero errors); shutdown exited 0; and the log had no Aegis/PacketEvents errors. The only ignored log noise was the unrelated PacketEvents update-check HTTP 403. This smoke covers startup, lifecycle, real client join, session binding, packet inspection and clean shutdown; it did not rerun the full hostile item/NBT payload matrix on Arclight. A vanilla-only protocol client did not complete NeoForge configuration in this test, so use a matching NeoForge client.

Version 2.3.0 makes native Netty auto-selected on Paper/Folia without PacketEvents. Live smoke on this build passed **12/12** on native Paper 1.21.1, 1.21.4, 1.21.8, 1.21.11 and 26.1.2, and on native Folia 1.21.11 and 26.1.2. Native packet probes passed **12/12** on Folia 1.21.11 and 26.1.2 (command rate, edit-book pages, custom payload and client-brand checks). Folia 1.21.11 with PacketEvents installed passed **11/11** with native selected; Spigot 1.21.11 auto-selected compatibility and passed **11/11**. Version 2.1.0 smoke and 2.2.0 decompression-bomb coverage remain valid; 32 unit tests pass. Paper 26.4 with Java 25 passed that earlier startup/enable smoke; 2.8.0–2.10.1 later extended live coverage to 26.2–26.4.1 below.

### 26.2–26.4.1 validation (2.10.0)

**Native runtime (Paper/Folia):** every server passed **17/17** checks.

| Server core | 26.2 | 26.3 | 26.4 | 26.4.1 |
|---|---|---|---|---|
| Paper | ✅ payload + rate suite | ✅ payload + rate suite | ✅ payload + rate suite | ✅ payload + rate suite |
| Folia | ✅ payload + rate suite | ✅ payload + rate suite | not available | not available |

**Compatibility runtime with PacketEvents 2.15.1:** `runtime-mode: auto` on Spigot/Purpur and forced on Paper; every run passed **17/17**.

| Server core | 26.2 | 26.3 | 26.4 | 26.4.1 |
|---|---|---|---|---|
| Paper (forced compatibility) | not tested | not tested | ✅ 17/17 | ✅ 17/17* |
| Purpur (auto compatibility) | ✅ 17/17 | ✅ 17/17 | ✅ 17/17 | ✅ 17/17* |
| Spigot (auto compatibility) | ✅ 17/17 | ✅ 17/17 | no distinct build | ✅ 17/17* |

`*` PacketEvents 2.15.1 passed the same suite on 26.4.1 but logs that 26.4.1 is unsupported (its newest listed version is 26.4). Those three runs are recorded as observations, not supported claims, until PacketEvents adds 26.4.1. Spigot BuildTools resolves both `--rev 26.4` and `--rev 26.4.1` to the same `spigot-26.4.1.jar`, so no distinct Spigot 26.4 artifact exists.

Java **25.0.5.1**: **15 runs**, each **17/17** (**255/255** checks): six native Paper/Folia runs (**102/102**) and nine compatibility runs (**153/153**). Of these, 12 runs (**204 checks**) are in configurations supported by PacketEvents 2.15.1; the three 26.4.1 compatibility observations account for **51 checks**.

- Paper **26.2 build 135**, **26.3 build 278**, **26.4 build 71**, **26.4.1 build 93**;
- Folia **26.2 build 7**, **26.3 build 31** (no Folia 26.4/26.4.1 build was published).
- Purpur **26.2 build 2633**, **26.3 build 2662**, **26.4 build 2667**, **26.4.1 build 2669**;
- Spigot **26.2 build 4648**, **26.3 build 4666**, **26.4.1 build 4682** (built with official BuildTools; `--rev 26.4` maps to the same 26.4.1 artifact).

Each run answered the public API in the expected runtime mode (`native-netty` or `packetevents-compat`). A fresh real protocol client then exercised six payload checks and two packet-rate checks: oversized `rename-item-length` (65 > 64), `book-pages` (31 > 30), `book-total-length` (20,000 > 18,000 chars), `container-click-slots` (65 > 64), `custom-payload-length` (8,193 > 8,192 bytes), `custom-brand-length` (129 > 128 chars), `packet-rate:command-suggestions` and `packet-rate:movement`. Every exploit was rejected and kicked, API `recentViolations(1)` reported the expected check, and the run ended with API `payload=6`, `packetRate=2`, zero IP auto-blocks, a clean stop and no plugin exceptions.

The test-only offline client was `@wp2508/minecraft-protocol` 1.69.10 (not bundled). Version 2.8.0 first covered 26.2–26.4.1 with a smaller 14-check join/rename suite; 2.9.0 expanded that to 17 checks and fixed 26.x packet accessor changes; 2.10.0 adds the Spigot/Purpur compatibility-core matrix. Other Bukkit-based forks were not individually tested.

Version 2.10.1 adds live **pre-zlib guard validation on 26.x**. A real protocol client joined with compression enabled and then wrote raw hostile frames directly to its TCP socket. Four representative servers passed **12/12** checks each (**48/48**): Paper 26.4.1 (native), Folia 26.3 (native), Purpur 26.4 (auto PacketEvents) and Spigot 26.3 (auto PacketEvents). A 10,000,000-byte zero buffer compressed to 9,738 bytes was rejected before zlib with `decompressed-frame-size`; a 600,000-byte compressed body with `compressed-frame-size`; and a malformed VarInt header with `compression-header`. Each run confirmed API `frameViolations` increased by 3, payload violations stayed unchanged, no IP auto-block occurred, the server stopped cleanly and no plugin exceptions were logged. The 2.10.1 jar differs from 2.10.0 only in release metadata.

Server jar hashes, test-client details, the full check list and scope limits are recorded in [docs/26x-validation.md](docs/26x-validation.md).

## Installation

### Paper/Folia 1.21.x and 26.x (recommended, zero dependencies)

1. Install Java 21 for 1.21.x or Java 25 for 26.x, and Paper/Folia 1.21.x/26.x.
2. Put `AegisPacketShield-2.31.0.jar` into `plugins/`.
3. Restart. No other plugin is required.
4. Check the console:

```text
[AegisPacketShield] AegisPacketShield 2.31.0 initialized the native Netty runtime on Paper 1.21.1.
[AegisPacketShield] AegisPacketShield 2.31.0 enabled in native-netty mode.
```

### Spigot/Purpur/Bukkit-based 1.21.x and 26.x with PacketEvents

1. Install Java 21 (for 1.21.x) or Java 25 (for 26.x) and your server core.
2. Put [PacketEvents 2.15.1+](https://modrinth.com/plugin/packetevents) into `plugins/` and start once to confirm it loads.
3. Put `AegisPacketShield-2.31.0.jar` into `plugins/` and restart.
4. Check the console:

```text
[AegisPacketShield] AegisPacketShield 2.31.0 initialized the PacketEvents compatibility runtime on ...
[AegisPacketShield] AegisPacketShield 2.31.0 enabled in packetevents-compat mode.
```

If PacketEvents is missing, the plugin disables itself and tells you to install it. `api-version: 1.21` and `softdepend: [packetevents]` are set in `plugin.yml`.

Spigot 1.21.11 was validated with Java 21 and PacketEvents 2.15.1. Paper/Folia can force this runtime with `runtime-mode: packetevents`, or fall back to it if native startup fails. PacketEvents must support your exact server build.

### Arclight NeoForge hybrid 1.21.1

1. Install Java 21 and a matching NeoForge client; the tested server was Arclight NeoForge 1.21.1-1.0.1 with NeoForge 21.1.192.
2. Put [PacketEvents 2.15.1+](https://modrinth.com/plugin/packetevents) and `AegisPacketShield-2.31.0.jar` into `plugins/`.
3. Keep `runtime-mode: auto` (or set `packetevents`) and restart. The startup log must say `initialized the PacketEvents compatibility runtime on Arclight 1.21.1`; Aegis does not install its native Netty hook on Arclight.
4. Confirm `aps status` shows `Online`/`Active sessions` for a joined player and `Item guard: enabled | Policy: structural` in the protection status.

See the hybrid compatibility section above for the exact 11/11 smoke scope.

## Commands

Main command: `/aegisps` — aliases `/aps`, `/ag`.

| Command | Purpose | Permission |
|---|---|---|
| `/aps help` | Show available subcommands | — |
| `/aps status` | TPS, online players, sessions, protection state and counters | `aegisps.command.status` |
| `/aps gui` | Open the recent-violations and blocked-IPs GUI | `aegisps.command.status` |
| `/aps reload` | Reload `config.yml` and `messages.yml`; old settings stay on error | `aegisps.command.reload` |
| `/aps alerts` | Toggle security alerts for yourself (persisted) | `aegisps.alerts` |
| `/aps alerts history [page]` | List persisted security alerts (8 per page, newest first) | `aegisps.command.status` |
| `/aps banip <ip> [duration\|perm] [reason]` | Block an IP and kick matching sessions | `aegisps.command.banip` |
| `/aps unbanip <ip>` | Remove an IP from the blocklist | `aegisps.command.banip` |
| `/aps listips [page]` | List blocked IPs (8 per page) | `aegisps.command.banip` |
| `/aps strikes [page]` | List active escalating-block strikes (8 per page, highest strike count first) | `aegisps.command.status` |
| `/aps strikes clear [ip]` | Clear all or one IP's strike history without changing active IP blocks | `aegisps.command.banip` |
| `/aps why <ip>` | Diagnose whitelist/block/strike/recent-violation state for an IP or existing guard key | `aegisps.command.status` |
| `/aps violations [page]` | List recent in-memory content-free violations (8 per page, newest first) | `aegisps.command.status` |
| `/aps debug <player> [seconds]` | Content-free packet log for one player; `0` disables | `aegisps.command.debug` |
| `/aps panic [on\|off] [seconds]` | Reject new non-whitelisted connections; `off` also clears attack mode | `aegisps.command.panic` |

Durations: `30s`, `10m`, `2h`, `7d`, `2w`, combinations like `1h30m`, or `perm`/`permanent`/`forever`. Without a duration the ban is permanent. If the token after the IP is not a duration, it starts the reason.

IPv6 is grouped by `connection-guard.ipv6-prefix-length` (`/64` default), so `/aps banip 2001:db8:1:2::10 perm` blocks the whole `2001:db8:1:2:0:0:0:0/64` group.

`/aps strikes clear` and `/aps strikes clear <ip>` require `aegisps.command.banip`; `/aps strikes [page]` requires `aegisps.command.status`. Clearing strike history never removes an IP from `blocked-ips.yml`.

`/aps why <ip>` requires `aegisps.command.status` and accepts an IPv4/IPv6 literal or an existing guard key from `/aps listips` / `/aps strikes`; tab-completion suggests blocked and strike keys.

`/aps violations [page]` requires `aegisps.command.status`, shows up to the latest 256 in-memory violations, 8 per page and newest first, with age, player, IP guard key, check and content-free detail; invalid pages are rejected.

`/aps alerts history [page]` requires `aegisps.command.status`; it reads the persisted `alerts-history.log` newest first (8 per page) with age, category and the generated alert text. The history and webhook are configured under `alerts.history` and `alerts.webhook-url`.

## Developer API

Since 2.4.0, add-ons can read metrics, recent violations and the blocklist, manage blocks, and open the operator GUI through a registered service:

```java
AegisPacketShieldApi api = Bukkit.getServicesManager().load(AegisPacketShieldApi.class);
if (api != null && api.isActive()) {
    AegisMetrics metrics = api.metrics();
    AntiBotStatus antiBot = api.antiBotStatus();
    ProxyStatus proxy = api.proxyStatus();
    List<ViolationRecord> recent = api.recentViolations(20);
    api.blockIp("203.0.113.7", Duration.ofMinutes(10), "Under attack");
    api.clearStrikeHistory("203.0.113.7");
    api.openHistoryGui(player);
}
```

The service is thread-safe for async and Folia threads, keeps the latest **256** content-free violations in memory, and shares the persistent blocklist with the plugin commands. `blockIp` applies the block immediately but does not kick sessions that are already online; use `/aps banip` when a ban must disconnect matching players. `antiBotStatus()` (since 2.5.0) exposes the current adaptive rate scale and counters; `proxyStatus()` (since 2.6.0) exposes forwarding state, resolved sessions and join denials; `strikes(int limit)` and `strikeStatus()` (since 2.15.0) expose active strike entries and the tracked/max/evicted summary; `blocklistStatus()` (since 2.17.0) exposes active automatic/manual block counts, the configured automatic cap and cap evictions; `clearStrikeHistory(...)` (since 2.19.0) clears one or all strike entries without changing IP blocks; `builderStatus()` (since 2.28.0) exposes builder-mode configuration and active session count; `bedrockStatus()` (since 2.29.0) exposes Bedrock-profile configuration, Floodgate API availability and active sessions. See [docs/API.md](docs/API.md) for every method, data type and threading detail.

## Permissions

| Permission | Purpose | Default |
|---|---|---|
| `aegisps.admin` | Parent of all command and alert permissions | OP |
| `aegisps.command.status` | `/aps status`, `/aps gui`, `/aps strikes [page]`, `/aps violations`, `/aps why` | false |
| `aegisps.command.reload` | `/aps reload` | false |
| `aegisps.command.banip` | `/aps banip`, `unbanip`, `listips`, `/aps strikes clear [ip]` | false |
| `aegisps.command.debug` | `/aps debug` | false |
| `aegisps.command.panic` | `/aps panic` | false |
| `aegisps.alerts` | Receive and toggle alerts | OP |
| `aegisps.bypass` | Bypass packet guard (not connection/frame limits) | false |
| `aegisps.builder` | Enter builder/printer mode (relaxes only the per-session `use-item` bucket by `rate-multiplier`) | false |

## Configuration

All settings live in [config.yml](src/main/resources/config.yml) with English comments. Every key is validated at load; an invalid value rejects the file with the exact YAML path. `/aps reload` applies validated settings to new and existing sessions.

Key settings (defaults):

| Setting | Default | Meaning |
|---|---:|---|
| `runtime-mode` | `auto` | `auto`, `native` or `packetevents` |
| `connection-guard.enabled` | `true` | Enable connection admission |
| `connection-guard.behind-proxy` | `false` | Skip admission/IP bans/panic on the proxy peer; enable proxy-aware post-login IP checks |
| `proxy.use-forwarded-address` | `true` | Use the server-forwarded client IP after login when `behind-proxy` is also true |
| `proxy.trusted-proxies` | `[]` (any peer) | Proxy peer IPs/CIDRs allowed to supply forwarded client addresses |
| `connection-guard.whitelist` | `[]` | Trusted IPs/IPv6 prefix keys or `*` |
| `connection-guard.max-connections-per-ip` | `6` | Concurrent connections per IP (also logged-in sessions per forwarded client IP); `0` disables |
| `connection-guard.handshake-rate-per-ip` / `handshake-burst-per-ip` | `2.0` / `4` | Per-IP connection rate/burst |
| `connection-guard.max-connections` | `2000` | Global concurrent connections; `0` disables |
| `connection-guard.global-handshake-rate` / `global-handshake-burst` | `250.0` / `500` | Global connection rate/burst |
| `connection-guard.auto-block.*` | see file | Auto-block after 8 violations in 60s for 300s |
| `connection-guard.auto-block.max-entries` | `50000` | Cap on active automatic block entries (range 100–10,000,000); oldest automatic entries are evicted in batches to ~90%, manual blocks are kept |
| `attack-mode.activation-threshold` / `frame-drop-threshold` | `25` / `500` | Overload counts that enable attack mode |
| `attack-mode.window-seconds` / `duration-seconds` | `10` / `30` | Detection window and duration |
| `anti-bot.enabled` / `adaptive-rate-limit` | `true` / `true` | Enable the adaptive layer and pressure-based rate scaling |
| `anti-bot.min-rate-scale` | `0.25` | Lowest fraction of per-IP/per-session budgets under pressure |
| `anti-bot.saturation-points` / `recovery-seconds` | `4.0` / `30` | Pressure needed to reach the floor, then seconds of calm to recover |
| `anti-bot.escalating-blocks` / `escalation-multiplier` | `true` / `2.0` | Enable repeat-offense escalation and its growth factor |
| `anti-bot.max-block-seconds` / `block-memory-seconds` | `86400` / `86400` | Escalated block cap and strike memory window |
| `frame-guard.max-frame-bytes` | `524288` | Maximum decompressed packet/frame size (hard cap 2 MiB) |
| `frame-guard.max-compressed-frame-bytes` | `524288` | Compressed payload cap enforced before zlib (both runtimes); old configs default it to `max-frame-bytes` |
| `frame-guard.frames-per-second` / `frame-burst` | `100.0` / `200` | Per-session frame/packet rate |
| `frame-guard.bytes-per-second` / `byte-burst` | `524288.0` / `2097152` | Per-session receive rate |
| `frame-guard.global-frames-per-second` / `global-frame-burst` | `100000.0` / `200000` | Server-wide budget |
| `packet-guard.total.rate` / `burst` | `150.0` / `300` | Total packets per player |
| `packet-guard.violation-level.enabled` / `kick-at` / `episode-seconds` / `decay-seconds` | `true` / `5` / `1` / `30` | Global defaults for per-family VL: drop, weight 1, min-vl 1, max-vl kick-at, episode/decay seconds, no punish command |
| `packet-guard.violation-level.family-policies.<family>` | `{}` | Optional overrides (`enabled`, `action: drop|kick`, `weight`, `min-vl`, `max-vl`, `episode-seconds`, `decay-seconds`, `punish-command`) for any rate-limit family plus `total`, `frame-rate`, `frame-bytes` |
| `packet-guard.rate-limits.*` | see file | 34 per-family limits |
| `packet-guard.payload-limits.*` | see file | Field limits (chat/commands/books/signs/containers/payloads/structure/jigsaw/recipes/cookies) and blocked custom channels |
| `packet-guard.item-guard.enabled` / `item-decoding-policy` | `true` / `structural` | Recursive item/NBT guard; policy `structural` (default, no ghosting), `creative` (deny creative-slot packets before decode) or `all` (deny container-click and creative-slot packets before decode) |
| `packet-guard.item-guard.max-item-depth` / `max-items-per-packet` / `max-components-per-item` | `4` / `1458` / `128` | Nested item depth, total non-empty items and patched components allowed per item |
| `packet-guard.item-guard.max-nbt-depth` / `max-nbt-elements-per-packet` / `max-list-array-elements` | `64` / `1800` / `256` | Recursive NBT depth/element and list/array limits per packet |
| `packet-guard.item-guard.max-profile-properties` / `max-profile-bytes` | `16` / `8192` | Profile component property count and UTF-8 byte limits |
| `packet-guard.item-guard.max-item-packet-bytes` | `65536` | Raw item-packet byte cap enforced before decode for container-click and creative-slot packets |
| `packet-guard.command-rules.*` | see file | Anchored blocked command prefixes and tab-completion prefixes/substrings, bypassed by packet-guard bypass; defaults exclude `/execute`, `/promote`, `/demote`, `/to` and `/calc` |
| `packet-guard.builder-mode.enabled` / `permission` / `auto-detect` | `true` / `aegisps.builder` / `true` | Manual builder permission and optional placement-burst auto-detection |
| `packet-guard.builder-mode.place-threshold` / `window-seconds` / `idle-seconds` / `rate-multiplier` | `10` / `2` / `30` / `4.0` | Auto activation after 10 placements in 2 s; use-item bucket 4x for 30 s after the last placement |
| `packet-guard.bedrock-profile.enabled` / `detect-floodgate` / `players` / `rate-multiplier` | `true` / `true` / `[]` / `2.0` | Floodgate-detected and listed Bedrock names get a per-session frame/byte/packet rate multiplier (1.0–5.0); no pre-login scaling |
| `alerts.cooldown-seconds` | `5.0` | Same-category alert cooldown |
| `alerts.webhook-url` | `""` | Optional http/https Discord-compatible webhook; empty disables delivery |
| `alerts.history.enabled` / `retention-days` / `max-entries` | `true` / `14` / `5000` | Persisted generated alert history; old entries are removed by age and batched cap eviction |

`rate` is packets per second; `burst` is the immediate token capacity (at least 1). Example: `chat: { rate: 3.0, burst: 5 }` allows five chat packets immediately, then averages three per second.

Rate-limit violations use an independent episode-gated Violation Level per family. The violating packet or frame is dropped and the corresponding `packetRateViolations`/`frameViolations` counter is incremented. A family's VL rises at most once per its `episode-seconds`, even if a lag burst drops many packets, by its `weight` with a `min-vl` floor; it decays by 1 per `decay-seconds` without another episode and kicks when it reaches `max-vl`. Defaults derive from the global fields: `action: drop`, `weight: 1`, `min-vl: 1`, `max-vl: kick-at`, episode `episode-seconds`, decay `decay-seconds`, empty `punish-command`. `family-policies` can override any of `enabled`, `action` (`drop` or `kick`), `weight`, `min-vl`, `max-vl`, `episode-seconds`, `decay-seconds` and `punish-command` for the 34 rate-limit families and `total`, `frame-rate`, `frame-bytes` (`builder-place` uses the `use-item` policy; `use-item: false` disables both). `enabled: false` removes that family's rate bucket while total/other checks remain; `action: kick` disconnects immediately on the first excess; a configured `punish-command` runs once after a policy kick with only `%player%` and `%check%` replaced (never `%detail%` or player input). `violation-level.enabled: false` makes every enabled policy kick immediately, restoring legacy behavior. **Behavior change from 2.29.0:** one shared per-session VL is replaced by per-family levels, so mixed-family violations no longer sum into one threshold; a single-family lag burst still adds at most one weighted award per episode. Payload/command/oversize/payload-header violations bypass VL and remain immediate kicks.

### Item/NBT decode guard (G1)

`packet-guard.item-guard` adds bounded item/NBT protection for serverbound `set_creative_slot` and `container_click` packets. In native mode a pre-decode handler runs after decompression and immediately before Paper/Folia's packet decoder; it reads the packet id from the live decoder dispatch table (no version-hardcoded ids), enforces the optional decode policy and rejects packets above `max-item-packet-bytes` before the vanilla item codec. After decode, `PacketInspector` recursively inspects the decoded item stack(s), including both the carried item and changed-slot items: item depth/count, component count, NBT depth/elements, NBT/component list/array sizes and profile properties/bytes. In PacketEvents mode the raw cap/policy runs before Aegis constructs any item wrapper, then the decoded PacketEvents item stacks are inspected before the vanilla handler. Checks are recorded as `item-packet-bytes`, `item-decode-policy`, `item-depth`, `item-count`, `item-components`, `item-nbt-depth`, `item-nbt-elements`, `item-list-elements`, `item-profile-properties`, `item-profile-bytes` and fail-closed `item-malformed`; each rejection increments `itemViolations`, while policy denials also increment `itemDecodeDenials`. `/aps status` shows the guard state, policy and both counters.

`item-decoding-policy` is intentionally explicit:

- `structural` (default, recommended): bound the raw packet before decode, then decode and inspect within the configured budgets. Legitimate items are not stripped or rewritten and there is no deliberate ghosting; a packet within the raw cap still incurs vanilla/PacketEvents decode cost before the recursive checks.
- `creative`: `structural`, plus reject every creative-slot packet before decode. Creative-slot updates can ghost until the client resyncs; container clicks still pass the structural guard.
- `all`: `structural`, plus reject every creative-slot and container-click packet before decode. Inventory clicks may ghost and stop applying; this is an emergency/known-good mode, not a default.

All item-guard keys are validated strictly with exact YAML paths; invalid policies, ranges or missing fields fail closed, and legacy configs without the section use the safe `structural` defaults above. The guard handles native `ItemStack`/`DataComponentPatch` shapes, Paper 1.21.11/26.x component-map fields, `ItemStackTemplate` nested items and authlib record accessors as well as PacketEvents `ItemStack`/NBT objects. It is a structural DoS budget, not an item-content allowlist or an anti-cheat.

### Alert history, webhook and suppression

An alert accepted by the per-category cooldown (including any folded `(suppressed: N)` suffix) is written to `plugins/AegisPacketShield/alerts-history.log` and optionally mirrored to `alerts.webhook-url`. Suppressed alerts are not recorded individually; their count is included in the next delivered alert. Staff alert delivery and `/aps alerts` toggles do not control persistence or the webhook.

History contains generated alert metadata only: player name, IP guard key, check name and detail (for example packet length compare) or block/attack/adaptive summaries. It never contains chat, command or book text. Records are stored newest-first by age, retained for `alerts.history.retention-days` (default 14, range 1–3650), and capped at `alerts.history.max-entries` (default 5000, range 100–100,000); once exceeded, oldest entries are evicted in a batch to about 90% of the cap. `alerts.history.enabled: false` stops new history writes while existing records remain viewable until retention removes them.

The webhook URL is validated as an absolute `http://` or `https://` URL and is treated as a secret: it never appears in plugin logs, and failures log only the exception class or HTTP status. Delivery uses one daemon thread, a 64-entry bounded queue, a 3s connect / 5s request timeout, and up to three attempts with 300 ms then 600 ms backoff for connection failures, HTTP 429 and 5xx. Other non-2xx responses are not retried. The payload is Discord-compatible JSON with `allowed_mentions.parse: []`, sanitized control characters and content capped below Discord's 2000-character limit. Under a prolonged outage the queue drops notifications (warning rate-limited to once per minute) instead of blocking the server; delivery is best-effort, not guaranteed.

History writes use a single daemon writer with a bounded 4096-task queue, appending lines for normal records and atomically rewriting the file on retention/cap compaction and shutdown. A hard crash before queued writes or shutdown can lose the newest history entries; `/aps alerts history` reads the in-memory newest records immediately. The file format is one tab-separated `timestampMillis<TAB>category<TAB>message` record per line with escaped backslashes/control characters.

### Command and tab-completion rules

`packet-guard.command-rules` adds content checks after the existing command/suggestion field-length limits and before vanilla dispatch. A match cancels the packet and kicks immediately:

- `blocked-command-prefixes`: anchored slash-command prefixes, checked case-insensitively after trimming, collapsing whitespace and adding a leading slash when absent. The shipped defaults target WorldEdit calculation/evaluation commands (`//calc`, `//eval`, etc.), HolographicDisplays `readtext`, PermissionsEx promote/demote forms, Multiverse selector-exploit forms and `/$`.
- `blocked-tab-prefixes`: literal case-insensitive prefix matches on the tab-completion text; trailing spaces are significant.
- `blocked-tab-substrings`: literal case-insensitive substring matches on the tab-completion text.

Defaults deliberately exclude `/execute`, generic `/promote`/`/demote`, single-slash `/to `/`/calc ` and the broad `*.` tab pattern; operators who need an LPX-style stricter list can add them. Because a match kicks, review custom rules on staging. `aegisps.bypass` and `bypass-players` skip all command/tab rules along with the rest of packet guard (connection and frame limits remain active). The violation check is `command-denied` or `command-suggestion-denied`; details contain only the matched rule, never the player's command text, so `/aps violations`, alerts and `alerts-history.log` remain content-free.

### Builder/printer mode

`packet-guard.builder-mode` relaxes **only** the per-session `use-item` bucket for builders and schematic-printer clients. Manual mode is active while the player holds the configured `permission` (`aegisps.builder` by default, not granted by `aegisps.admin`). With `auto-detect: true`, `place-threshold` block-placement packets within `window-seconds` activate the mode, and it stays active for `idle-seconds` after the last placement (each placement refreshes the deadline). Automatic activation emits one `builder` alert per activation.

The relaxed bucket uses `use-item` rate and burst multiplied by `rate-multiplier` (default `4.0`, allowed `1.0`–`20.0`), and adaptive pressure still scales it down. Total-packet, frame, byte, payload and command/tab limits are unchanged. In the native runtime the trigger is `ServerboundUseItemOnPacket`; in compatibility mode it is PacketEvents `PLAYER_BLOCK_PLACEMENT`. `/aps status` shows builder state, auto-detect, active sessions and the effective use-item percentage; `api.builderStatus()` returns the same snapshot. This is a bounded relaxation, not a bypass: an attacker that triggers auto mode still receives the multiplied cap, and `/aps` rate handling remains unchanged.

### Geyser/Floodgate Bedrock profile

`packet-guard.bedrock-profile` applies a per-session rate multiplier to Bedrock players. A player is profiled when Floodgate's optional API identifies the UUID as a Bedrock player (`detect-floodgate: true`) or when the normalized player name appears in `players`. Floodgate is loaded only by reflection, so the plugin does not require it; when its API classes are unavailable the explicit list still works, and `/aps status` plus `api.bedrockStatus()` report `API: unavailable`/`available`.

The multiplier (default `2.0`, allowed `1.0`–`5.0`) scales per-session frame, byte, total-packet and packet-family budgets, including the builder bucket, and is still multiplied by adaptive anti-bot pressure. Maximum frame/payload sizes, payload/command rules, and pre-login/IP/global admission are unchanged. This keeps Java players on the normal profile and does not grant an unbounded bypass: an active Bedrock profile still drops above its scaled caps and accumulates rate VL. `rate-multiplier: 1.0` removes the relaxation; `detect-floodgate: false` makes only explicit `players` entries match.

### Adaptive anti-bot

The `anti-bot` section adapts existing limits instead of replacing them. Each handshake rejected by the global connection bucket adds `1` pressure point; each frame dropped by the global frame bucket adds `0.25`. Pressure decays linearly over `recovery-seconds`, and the current scale moves in 5% steps between `min-rate-scale` and `1.0`. The scale is applied to each IP's handshake bucket and to every session's frame, byte, total-packet and packet-family buckets without resetting consumed-token history. Maximum frame/payload sizes never change, and connection-whitelisted addresses still bypass admission. The `/aps status` output shows the current rate scale, number of times limits tightened, and escalated-block count; the same snapshot is available as `api.antiBotStatus()`.

Escalating auto-blocks start from `connection-guard.auto-block.duration-seconds`. A second auto-block for the same IP guard key inside `block-memory-seconds` multiplies the duration by `escalation-multiplier`, and further repeats continue up to `max-block-seconds`. `/aps unbanip` and `api.unblockIp(...)` forget that IP's strike history; otherwise strikes expire after the memory window. Recent strike state is persisted in `plugins/AegisPacketShield/block-strikes.yml` and reloaded at startup, so escalation continues across restarts. The map and file are capped by `max-strike-entries` (default 50,000): when the cap is exceeded, the oldest entries are evicted in a batch down to about 90% of the cap. Automatic updates are flushed by maintenance (every 30 seconds) and clean shutdown, so a hard crash before a flush can lose the newest automatic update. Manual command/API mutations (`/aps banip`, `/aps unbanip`, `/aps strikes clear`, `/aps reload`, `api.blockIp(...)`, `api.unblockIp(...)`, `api.clearStrikeHistory(...)`) are flushed to `blocked-ips.yml` and `block-strikes.yml` immediately. When escalation is enabled, `max-block-seconds` must be at least the configured base duration. Configs created before 2.5.0 without an `anti-bot` section load with the defaults shown above; a partially present section is validated strictly, and an older section without `max-strike-entries` uses the default.

Automatic IP blocks are separately bounded by `connection-guard.auto-block.max-entries` (default 50,000, range 100–10,000,000). The limit applies to the in-memory blocklist and `blocked-ips.yml`: when active automatic entries exceed it, the oldest automatic blocks are evicted in a batch to about 90% of the cap (on the next auto-block, maintenance tick, startup load, or `/aps reload`). Manual and permanent blocks are never evicted by this limit. `blocked-ips.yml` records an `automatic` flag; legacy entries without it are treated as automatic only when their reason is `connection limit exceeded` or starts with `packet exploit: `. An older config without `connection-guard.auto-block.max-entries` uses the default. `/aps status` shows active automatic/manual entries, the configured automatic cap and cap evictions since startup; the same snapshot is available as `api.blocklistStatus()`.

Strike history can be cleared without lifting blocks: `/aps strikes clear` clears all entries and `/aps strikes clear <ip>` clears one IP literal (IPv6 is normalized to its guard key); the API equivalents are `api.clearStrikeHistory()` and `api.clearStrikeHistory(ipOrGuardKey)`. Active blocks in `blocked-ips.yml` remain unchanged. Cleared history is flushed to disk immediately, and a later offense from that key starts again from the base auto-block duration.

Both runtimes install a guard before zlib decompression. Native Paper/Folia reacts to Paper's compression event; when Paper/Folia use the compatibility runtime (forced or fallback), it reacts to the same event, while Spigot/Bukkit uses PacketEvents' outbound `SET_COMPRESSION` event. The guard rejects malformed compression headers, compressed payloads above `frame-guard.max-compressed-frame-bytes`, and frames declaring a decompressed size above `frame-guard.max-frame-bytes` before the output buffer is allocated. After decompression, the frame guard and PacketEvents checks still enforce size and rate budgets.

### Behind a proxy (Velocity / BungeeCord)

Run a proxy to terminate player connections and keep volumetric DDoS protection, pre-login connection limits, attack mode and panic on the proxy or host. On the backend, first configure the server's own player-information forwarding so `Player#getAddress()` and login events expose the real client IP:

- **Velocity modern forwarding (recommended):** Paper/Folia `server.properties` `online-mode=false`, `spigot.yml` `settings.bungeecord: false`, and `config/paper-global.yml`:
  `proxies.velocity.enabled: true`, `online-mode` matching the proxy, and `secret` matching `forwarding.secret`.
- **BungeeCord-compatible legacy forwarding:** `spigot.yml` `settings.bungeecord: true`; Paper/Folia also set `proxies.bungee-cord.online-mode` to match the proxy. Legacy forwarding is **unsigned** — restrict the backend port to the proxy IP at the firewall and use `proxy.trusted-proxies`.

Then enable the plugin's proxy mode:

```yaml
connection-guard:
  behind-proxy: true
proxy:
  use-forwarded-address: true
  trusted-proxies:
    - 127.0.0.1
    - 10.0.0.0/8
```

`behind-proxy: true` skips pre-login admission, handshake limits, global connection caps, IP bans, attack mode and panic for the proxy peer, so the proxy itself is never blocked as one IP. Frame and packet guards keep running. With `use-forwarded-address: true`, a logged-in player's server-forwarded address is adopted as the guard key only when the TCP peer matches `trusted-proxies` and the forwarded address differs from the proxy peer. From then on that real IP is used for blocklist checks, `max-connections-per-ip` session limits, packet auto-blocks when `block-on-packet-violation` is enabled, `/aps banip`/`unbanip` eviction, alerts, violation history and debug logs. IPv6 still groups by `ipv6-prefix-length`; `connection-guard.whitelist` and the blacklist apply to the forwarded key, with the blacklist taking priority.

Checks run in `PlayerLoginEvent` where possible; when the Netty session is not reachable there (a Folia fallback), blocklist and obvious session-limit violations are still denied from event addresses, and the remaining atomic reservation runs on the next region tick after join. If the peer is not trusted, or no distinct forwarded address is present, the plugin keeps the proxy address as the session key and does not apply per-client IP checks. An empty `trusted-proxies: []` trusts the server's forwarding configuration for every peer; set an explicit list on exposed backends, especially with legacy forwarding. `/aps status` shows the proxy mode, trusted-rule count, resolved sessions and join denials; `api.proxyStatus()` returns the same snapshot.

Per-IP handshake throttling, global pre-login admission and adaptive per-IP admission tightening cannot see the client IP before login and remain disabled behind a proxy; per-session frame/byte/packet limits and adaptive tightening of those per-session budgets still follow global frame pressure. Put connection-flood protection on the proxy/host. `behind-proxy` and forwarding behavior are the same in the native and PacketEvents runtimes; live validation used Paper 1.21.11 with Velocity 3.5.1 (modern and legacy forwarding, native and PacketEvents runtimes) and Folia 1.21.11 with Velocity modern forwarding.

## Security validation

The native runtime was red-team tested as an external attacker on Paper 1.21.1 build 133:

- **28/28 network checks**: single-IP burst auto-block, slowloris, malformed/state-confused connections, a 700-source distributed handshake flood (attack mode activated, TPS stayed 20.00, ~3 MB working-set growth), recovery after attack mode, and IP-ban persistence across restart.
- **23/23 in-game protocol checks**: boundary tests at limit and limit+1 for rename, brand, custom payload, books, command blocks, commands, tab-complete and container clicks; rate-limit checks for chat, command suggestions, custom payload, swing, command, movement and container clicks; 12-bot legitimate-rate mixed load with no false kicks.
- Fixed in 1.0.1 and retained in 2.0.0: nested movement packets are classified for the `movement` limit, and the client-brand length limit works with Paper's `DiscardedPayload` decoding.

Version 2.0.0 adds the PacketEvents compatibility runtime and was tested through live servers across the matrix above: startup/lifecycle, real protocol join, payload-violation kick, handshake-burst auto-block, unblock, status and reload on Paper 1.21.1 (native and PacketEvents), Paper 1.21.4, Paper 1.21.8, Paper 1.21.11, Paper 26.1.2 (Java 25), Spigot 1.21.1, Spigot 1.21.11 and Spigot 26.1.2 (Java 25). The dedicated PacketEvents payload suite passed 10/10 on Paper 1.21.11, Paper 26.1.2, Spigot 1.21.11 and Spigot 26.1.2.

Version 2.3.0 makes the native Netty runtime auto-selected on Paper/Folia 1.21.x and 26.x without PacketEvents. Live validation on the 2.3.0 build: **32 unit tests**; native smoke **12/12** on Paper 1.21.1, 1.21.4, 1.21.8, 1.21.11 and 26.1.2, and on Folia 1.21.11 and 26.1.2; native packet probes **12/12** on Folia 1.21.11 and 26.1.2 (command rate, edit-book pages, custom payload and brand length); Folia 1.21.11 with PacketEvents installed **11/11** with native selected; Spigot 1.21.11 auto-selected compatibility and passed **11/11**. Earlier validation: 2.1.0 added Folia support and native pre-zlib; 2.2.0 extended pre-zlib to the compatibility runtime, with **10/10** on native Paper 1.21.1 and **11/11** each on Folia 1.21.11, Folia 26.1.2 and Spigot 1.21.11.

Version 2.4.0 adds the public `AegisPacketShieldApi` service, a bounded 256-entry content-free violation history and the `/aps gui` operator menu. Live validation on the 2.4.0 build: **34 unit tests**; the observability suite passed **11/11** on both Paper 1.21.11 and Folia 1.21.11 (service registration, live metrics, recent-violation history, block/isBlocked/blockedIps/unblock, GUI open, GUI click re-render, clean stop and no plugin exceptions).

Version 2.5.0 adds adaptive anti-bot rate scaling and escalating auto-blocks. Live validation on the final 2.5.0 build: **49 unit tests**; **75/75** anti-bot checks across six live runs on Paper 1.21.11 and Folia 1.21.11 with native Netty, plus Paper 1.21.11 forced onto the PacketEvents compatibility runtime with PacketEvents 2.15.1. Each of the three runtime configurations passed **11/11** adaptive checks and **14/14** escalation checks (adaptive tightening and recovery, alert/status/API visibility, 2s→6s→10s block durations, capped escalation counter, manual unban reset, clean stop and no plugin exceptions). Earlier API, GUI, pre-zlib, payload and smoke coverage remains in place.

Version 2.6.0 adds proxy-aware real client identity behind Velocity/BungeeCord forwarding. Live validation on the final 2.6.0 build: **62 unit tests**; **127/127** proxy checks across five live runs using Velocity 3.5.1 and Minecraft 1.21.11:

- Paper 1.21.11 native + Velocity modern forwarding: **29/29**;
- Folia 1.21.11 native + Velocity modern forwarding: **29/29**;
- Paper 1.21.11 forced onto the PacketEvents runtime + Velocity modern forwarding: **29/29**;
- Paper 1.21.11 native + Velocity BungeeCord-compatible legacy forwarding: **24/24**;
- Paper 1.21.11 native + Velocity modern forwarding with a `trusted-proxies` peer mismatch: **16/16**.

The proxy suite covered forwarded client IP visibility, per-IP session limits, `/aps banip` eviction of only the matching client, blocklist join denial, packet-exploit auto-blocking of the real IP, `proxyStatus()` and `/aps status`, trusted-peer rejection, clean proxy/backend shutdown and no plugin exceptions. A Folia-specific join-kick crash found during this validation was fixed by moving the gate to `PlayerLoginEvent` with a next-tick fallback.

Version 2.8.0 extends live validation across **Paper 26.2, 26.3, 26.4 and 26.4.1** and **Folia 26.2 and 26.3** on Java **25.0.5.1**. Six fresh servers passed **14/14** checks each (**84/84**): native Netty startup, API service state, `/aps status`, API block/unblock, status ping through connection/frame guard, real protocol join, normal position packet, rejection/kick of an oversized `rename-item-length` payload with API `payload=1`, clean stop and no plugin exceptions. The test-only protocol client was `@wp2508/minecraft-protocol` 1.69.10 (offline mode). The broader multi-family payload probes remain validated through 26.1.2; Spigot/Purpur/Bukkit 26.2+ and Folia 26.4 (not published) were not tested.

Version 2.9.0 adapts packet inspection to Paper/Folia 26.x accessor changes and expands 26.x live validation to the payload/rate suite described above. `ServerboundCommandSuggestionPacket#command()`, `ServerboundSignUpdatePacket#lines()` returning a list and `ServerboundContainerClickPacket#changedSlots()` are now supported alongside legacy accessors; all three fixes have unit tests. Container clicks, book pages/total length, custom payloads, brand length, command-suggestion rate and movement rate were exercised live on all six servers. On the final 2.9.0 build: **65 unit tests**; six native 26.x runs **17/17** each (**102/102**); Paper 26.4 on PacketEvents 2.15.1 **17/17**. Some payload boundaries (chat length, command length, book-page length and suggestion length) cannot all be exercised through valid 26.x client traffic, so those checks remain unit-tested; the suggestion accessor itself is exercised by the live rate probe with no inspection warning. No Folia 26.4/26.4.1 build was available, and Spigot/Purpur/Bukkit 26.2+ was not tested.

Version 2.10.0 adds live compatibility-core validation without changing the protection runtime from 2.9.0. On the final 2.10.0 build: **65 unit tests**; **15 runs** passed **17/17** each (**255/255** checks) — six native Paper/Folia runs, two forced PacketEvents runs on Paper, four Purpur runs with `runtime-mode: auto`, and three Spigot runs with `auto`. **Twelve runs (204 checks)** are in configurations supported by PacketEvents 2.15.1; three 26.4.1 compatibility runs (Paper forced, Purpur auto, Spigot auto; **51 checks**) passed 17/17 but are observations because PacketEvents 2.15.1 reports 26.4.1 unsupported. Purpur 26.2–26.4 and Spigot 26.2/26.3 are supported compatibility-core additions. Spigot BuildTools resolves `--rev 26.4` to the 26.4.1 artifact, so no distinct Spigot 26.4 build exists. No Folia 26.4/26.4.1 build exists, and other Bukkit-based forks were not individually tested.

Version 2.10.1 adds live pre-zlib validation without changing the runtime from 2.10.0. On the final 2.10.1 build: **65 unit tests**; **4 runs × 12/12 = 48/48** raw-frame checks on Paper 26.4.1 native, Folia 26.3 native, Purpur 26.4 auto-PacketEvents and Spigot 26.3 auto-PacketEvents. Each run verified a 10,000,000-byte decompression bomb compressed to 9,738 bytes (`decompressed-frame-size`), a 600,000-byte compressed body (`compressed-frame-size`) and a malformed compression header (`compression-header`), with API `frameViolations` +3, unchanged payload counter, no auto-block, clean stop and no plugin exceptions. The 2.10.1 jar differs from 2.10.0 only in release metadata.

Version 2.11.0 adds persistent escalating-block strike history (`block-strikes.yml`). On the final 2.11.0 build: **67 unit tests**; **30/30** live restart checks across two servers — **15/15** on Paper 26.4.1 native and **15/15** on Purpur 26.4 auto-PacketEvents. With a 1-second base auto-block and `block-on-packet-violation: true`, real `rename-item-length` exploits produced 1 s then 2 s blocks; after a clean restart the next exploit produced a 4 s block, continuing from the persisted strike count. The file recorded 2 strikes after the first shutdown and 3 after the second; API block durations, clean stops and exception checks all passed.

Version 2.12.0 extends the reproducible benchmark suite to **Paper 26.4.1 on Java 25** with an isolated test-only 26.x protocol client; the protection runtime is unchanged from 2.11.0 and **67 unit tests** remain green. The clean-tree benchmark at commit `3e38954` completed **24/24 runs** with **0 failures**. On the 26.4.1 profile: legitimate load kept 8/8 clients online with 0 disconnects; under a 500 look-packets/s flood Aegis disconnected 8/8 clients and reduced packets written to 760 vs 10,240, CPU to 23.1% vs 56.1% and p95 tick to 3.82 ms vs 4.47 ms; a 2,000-connection handshake flood closed 1,345 connections before grace vs 0, at 65.4% CPU vs 62.7% and TPS ≈20. The single ~75 ms packet-flood tick matched the mass-disconnect control (72.9 ms Aegis / 70.2 ms vanilla), not inspection cost. LPX was not run; the full report is [benchmarks/results/2026-12-28-paper-26.4.1/report.md](benchmarks/results/2026-12-28-paper-26.4.1/report.md).

Version 2.13.0 hardens persistent escalating blocks: the strike map and `block-strikes.yml` are bounded by `anti-bot.max-strike-entries` (default 50,000), evicting the oldest guard keys in a batch down to ~90% when exceeded. On the final 2.13.0 build: **69 unit tests**; tests cover the cap across 150 keys (map ≤ 100 with a cap of 100), oldest-entry eviction, persistence of the newest entries and legacy configs without the new key. No packet, frame, proxy, benchmark or adaptive-rate logic changed from 2.12.0; prior final-build validation remains applicable.

Version 2.14.0 makes the persistent strike history operator-visible. `/aps strikes [page]` lists active guard keys (8 per page), ordered by strike count and then recency, with last-offense age; the header shows tracked/max/evicted counts. `/aps status` adds a `Strike history: tracked/max guard keys, evicted since startup` line, and help/tab-completion include the command. Expired entries are hidden and invalid page numbers are rejected. On the final 2.14.0 build: **70 unit tests** (including snapshot ordering/expiry and eviction counting) and **18/18 live smoke checks** — 9/9 on Paper 26.4.1 native and 9/9 on Purpur 26.4 auto-PacketEvents with a seeded `block-strikes.yml` containing two active and one expired entry. The live smoke confirmed header totals, ordering/counts, expired-entry hiding, invalid-page handling, the status line, help output, clean shutdown and no exceptions. No packet/frame/benchmark or anti-bot policy semantics changed; this release only exposes snapshot/eviction state.

Version 2.15.0 exposes strike history through the public API. `strikes(int limit)` returns up to `limit` active `StrikeInfo` entries ordered by strike count and then recency (non-positive returns an empty list); `strikeStatus()` returns a `StrikeStatus` summary with tracked entries, the configured maximum and cap evictions. Both methods are default methods on `AegisPacketShieldApi` for implementer compatibility and are overridden by the plugin service. On the final 2.15.0 build: **72 unit tests** (record validation added) and **8/8 live API smoke checks** — 4/4 on Paper 26.4.1 native and 4/4 on Purpur 26.4 auto-PacketEvents with seeded active/expired strikes (`tracked=2`, `max=50000`, `evictions=0`, ordered 3-strike then 1-strike entries, limit/zero handling). No packet/frame/proxy/benchmark or strike-policy semantics changed from 2.14.0.

Version 2.16.0 bounds automatic IP blocks with `connection-guard.auto-block.max-entries` (default 50,000, range 100–10,000,000). When active automatic entries exceed the cap, the oldest are evicted in a batch to about 90%; manual and permanent blocks remain untouched. The `automatic` flag is persisted in `blocked-ips.yml`, and legacy entries without it are inferred from the known automatic reason strings. Enforcement runs on auto-block creation, startup load, maintenance and `/aps reload`, so an existing oversized file is trimmed even without new attack traffic. On the final 2.16.0 build: **75 unit tests** (cap eviction/persistence, legacy-flag inference, config default/range validation) and **26/26 live startup cap checks** — 13/13 on Paper 26.4.1 native and 13/13 on Purpur 26.4 auto-PacketEvents. With `max-entries: 100` and a seeded `blocked-ips.yml` containing 130 legacy automatic blocks plus one manual block, the API and persisted YAML showed 90 automatic + 1 manual entries, oldest evicted, newest retained, inferred flags written as `automatic`, and a clean shutdown with no plugin errors. No packet, frame, adaptive-rate, strike-policy, proxy or benchmark logic changed from 2.15.0.

Version 2.17.0 exposes automatic-block cap state to operators. `/aps status` adds an `Auto-block cap:` line with active automatic/manual block counts, the configured automatic cap and automatic cap evictions since startup; `api.blocklistStatus()` returns the same snapshot as an immutable `BlocklistStatus` and is a default interface method for implementer compatibility. Only active, unexpired blocks are counted; the eviction counter resets when the runtime loads the blocklist at startup and is not reset by `/aps reload`. On the final 2.17.0 build: **76 unit tests** (blocklist stats/eviction counting, reset on load, `BlocklistStatus` validation) and **34/34 live API/status checks** — 17/17 on Paper 26.4.1 native and 17/17 on Purpur 26.4 auto-PacketEvents. With a cap of 100 and 130 legacy automatic blocks plus one manual block seeded in `blocked-ips.yml`, `blocklistStatus()` returned 91 active / 90 automatic / 1 manual / cap 100 / 40 evictions, `/aps status` showed `Auto-block cap: 90/100 automatic entries, 1 manual, 40 evicted since startup`, and persisted YAML retained 90 automatic + 1 manual with the newest automatic entry present and the oldest removed. No packet, frame, adaptive-rate, strike-policy, proxy or benchmark logic changed from 2.16.0.

Version 2.18.0 extends decoded-payload validation to structure and jigsaw blocks. New `packet-guard.payload-limits` keys with defaults: `structure-name-chars` (128), `structure-metadata-chars` (128), `jigsaw-name-chars` (128), `jigsaw-target-chars` (128), `jigsaw-pool-chars` (128) and `jigsaw-final-state-chars` (2048). Both runtimes reject over-limit fields before the vanilla handler; legacy configs without these keys use the defaults. On the final 2.18.0 build: **79 unit tests** and **36/36 live packet checks** — 12/12 on each of Paper 26.4.1 native (Java 25), Purpur 26.4 auto-PacketEvents (Java 25) and Paper 1.21.1 native (Java 21). Each run accepted boundary structure/jigsaw packets (name 128, jigsaw ids 128, finalState 2048; the smoke config set `structure-metadata-chars: 64` and accepted metadata 64) and kicked six oversized packets with the expected check (`structure-name-length` at 129, `structure-metadata-length` at 65, jigsaw name/target/pool at 129 and `jigsaw-final-state-length` at 2049). `/aps status` reported 6 payload violations and zero auto-blocks, with clean shutdowns and no plugin errors. No frame, connection, adaptive-rate, strike-policy, proxy or benchmark logic changed from 2.17.0.

Version 2.19.0 adds operator and API control over strike history without lifting blocks. `/aps strikes clear` clears all strike entries and `/aps strikes clear <ip>` clears one IP literal (IPv6 is normalized to its guard key); both require `aegisps.command.banip`, tab-completion and help include them, and invalid/missing/extra arguments are handled. The public API adds default methods `clearStrikeHistory()` (returns removed count) and `clearStrikeHistory(ipOrGuardKey)` (returns whether an entry was removed); the one-argument method accepts IPv4/IPv6 address literals with IPv6 normalized by the configured prefix. Active entries in `blocked-ips.yml` are unchanged, and cleared history persists on the next maintenance/shutdown flush. On the final 2.19.0 build: **80 unit tests** and **58/58 live checks** — 29/29 on Paper 26.4.1 native and 29/29 on Purpur 26.4 auto-PacketEvents. With four seeded strike entries (including an IPv6 guard key) and one manual block, live checks verified API single/all clearing, command single/all clearing, empty/invalid/missing/extra-argument responses, tab completion, help/status output, cleared persisted strike file, preserved manual block, and clean shutdown. No packet, frame, connection, adaptive-rate-policy, proxy or benchmark logic changed from 2.18.0.

Version 2.20.0 adds decoded-payload limits for recipe IDs and cookie responses. New `packet-guard.payload-limits` keys with defaults: `recipe-id-chars` (128), `cookie-key-chars` (128) and `cookie-payload-bytes` (5120); legacy configs without them use the defaults. `ServerboundPlaceRecipePacket` and `ServerboundRecipeBookSeenRecipePacket` recipe strings are checked on 1.21.x where the field is a `ResourceLocation`; 26.x uses numeric `RecipeDisplayId` values, so no string check applies and normal numeric packets are accepted. Cookie response key/payload are checked in both runtimes (`cookie-key-length`, `cookie-payload-length`). On the final 2.20.0 build: **82 unit tests** and **26/26 live checks** — 8/8 on Paper 26.4.1 native and 8/8 on Purpur 26.4 auto-PacketEvents (cookie key 129 and payload 65 against the smoke cap of 64 were kicked; numeric recipe packets were accepted; `/aps status` showed 2 payload violations), plus 10/10 on Paper 1.21.1 native (recipe boundary 128 accepted; cookie key/payload and place-recipe/recipe-book 129 kicked; 4 payload violations). All runs had zero auto-blocks and clean shutdowns. Because vanilla disconnects an unsolicited cookie boundary response as `unexpected_query_response`, cookie boundary acceptance (key 128/payload 5120) is covered by unit tests while the live cookie checks verify over-limit interception before vanilla and the configurable lower cap. No frame, connection, adaptive-rate, strike-policy, proxy or benchmark logic changed from 2.19.0.

Version 2.21.0 adds `/aps why <ip>` diagnostics: the output shows the normalized guard key and whitelist state, active block source (manual/automatic), reason and remaining duration, strike count and last-offense age, and the number/latest check/age of recent in-memory violations for that key. It accepts IPv4/IPv6 literals or existing guard keys and tab-completes blocked and strike-history keys. On the final 2.21.0 build: **82 unit tests** and **40/40 live checks** — 20/20 on Paper 26.4.1 native and 20/20 on Purpur 26.4 auto-PacketEvents. The smoke seeded a manual permanent block, an automatic temporary block, a whitelisted-but-blocked IP and three strikes (including an IPv6 `/64`), then generated a real `rename-item-length` violation; diagnostics matched all cases, tab completion/help/usage/invalid-IP output passed, and shutdowns were clean. No packet, frame, connection, adaptive-rate, strike-policy, proxy or benchmark logic changed from 2.20.0.

Version 2.22.0 makes manual and API mutations durable immediately. `/aps banip`, `/aps unbanip`, `/aps strikes clear`, `/aps reload`, `api.blockIp(...)`, `api.unblockIp(...)` and `api.clearStrikeHistory(...)` now flush dirty `blocked-ips.yml` / `block-strikes.yml` synchronously; automatic updates remain coalesced and flush on maintenance/shutdown. On the final 2.22.0 build: **82 unit tests** and **26/26 live checks** — 13/13 on Paper 26.4.1 native and 13/13 on Purpur 26.4 auto-PacketEvents. With four seeded strikes, a probe read the files immediately after API block/unblock, command ban/unban, API/command single strike clear and API all-strike clear; every mutation was on disk before shutdown, with clean shutdowns and no plugin errors. No packet, frame, connection, adaptive-rate-policy, strike-policy, proxy or benchmark semantics changed from 2.21.0.

Version 2.23.0 adds `/aps violations [page]`, giving console and HTTP-less operators paginated access to the same bounded 256-entry content-free violation history exposed by the API and GUI. It lists 8 entries per page, newest first, with age, player, IP guard key, check name and content-free detail; invalid pages and an empty history have distinct replies. On the final 2.23.0 build: **82 unit tests** and **48/48 live checks** — 24/24 on Paper 26.4.1 native and 24/24 on Purpur 26.4 auto-PacketEvents. Ten real `rename-item-length` violations produced an empty initial history, page 1 with the newest 8 entries in order, page 2 with the oldest 2 entries, correct invalid-page output and help text; shutdowns were clean with no plugin errors. No packet, frame, connection, adaptive-rate-policy, strike-policy, proxy or benchmark semantics changed from 2.22.0.

Version 2.24.0 adds a per-session Violation Level (VL) for rate limits, matching LPX's publicly described goal of accurate spam-packet counting without false flags. Excess rate-limited packets/frames are dropped and add 1 VL; VL decays by 1 every `decay-seconds`; the session is kicked only when VL reaches `kick-at` (default 5/30 s). Payload, oversized-frame and pre-zlib violations still kick immediately, and `enabled: false` restores immediate rate kicks. On the final 2.24.0 build: **85 unit tests** and **18/18 live checks** — 9/9 on Paper 26.4.1 native and 9/9 on Purpur 26.4 auto-PacketEvents. A client sending excess valid `name_item` packets stayed connected below the threshold, still stayed below after a 1.4 s decay interval with 3 more excess packets, and was kicked on the fifth accumulated VL with `packet-rate:rename-item`; a payload violation still kicked immediately with `rename-item-length`. `/aps status` showed 6 rate violations and 1 payload violation, zero auto-blocks, and clean shutdowns. This intentionally changes rate-kick timing from 2.23.0; earlier payload-check evidence remains applicable.

Version 2.25.0 fixes a flaw in the 2.24.0 VL count: charging one VL per dropped packet let a legitimate lag burst (many packets flushed in one tick) add several VL at once and trigger the false kick VL was meant to prevent. VL is now episode-based: at most one VL per `episode-seconds` (default 1 s), however many packets that burst drops. Decay remains one point per `decay-seconds`; the drop is the protection and `kick-at` only bounds session lifetime. On the final 2.25.0 build: **87 unit tests** and **24/24 live checks** — 12/12 on Paper 26.4.1 native and 12/12 on Purpur 26.4 auto-PacketEvents 2.15.1. With a near-zero `rename-item` rate and a burst capacity of 2, a 10-packet burst dropped 8 packets but stayed at 1 VL and alive; three further bursts in later episodes raised VL to 4 and stayed alive; a decay interval followed by one more burst stayed below the kick threshold; one final episode reached VL 5 and kicked with `packet-rate:rename-item`. A payload violation still kicked immediately with `rename-item-length`; `/aps status` showed 21 rate violations, 1 payload violation, zero auto-blocks, and clean shutdowns. Rate-kick timing and configuration change from 2.24.0; payload checks are unchanged.

Version 2.26.0 adds a persisted alert journal and an optional Discord-compatible webhook. Accepted alerts (after the per-category cooldown, with suppressed counts folded in) are written to `alerts-history.log` with retention/entry caps and exposed through `/aps alerts history [page]`; the webhook mirrors them asynchronously with queue/retry limits and secret-safe logging. On the final 2.26.0 build: **99 unit tests** and **42/42 live checks** — 21/21 on Paper 1.21.1 native and 21/21 on Paper 1.21.1 forced onto PacketEvents 2.15.1. Each run triggered a real `rename-item-length` payload kick, received exactly one local loopback webhook with `application/json`, the expected check text and `allowed_mentions.parse: []`, and confirmed the webhook secret path was absent from the server log. `/aps alerts history` showed one stored packet alert; `alerts-history.log` contained one escaped line; after a clean restart the same one record was still shown and the webhook was not resent. Both runs shut down cleanly with no plugin errors. No packet, frame, VL, adaptive-rate, strike or proxy semantics changed from 2.25.0; 26.x and Purpur were not re-run for this alert-only release.

Version 2.27.0 adds command and tab-completion content rules (`packet-guard.command-rules`), closing comparison gap G6. Anchored command prefixes and literal tab prefixes/substrings are matched case-insensitively; commands normalize whitespace and a missing leading slash, while tab trailing spaces remain significant. On the final 2.27.0 build: **107 unit tests** and **32/32 live checks** — 16/16 on Paper 1.21.1 native and 16/16 on Paper 1.21.1 forced onto PacketEvents 2.15.1. Each run verified a real tab-complete `//calc …` kick with `command-suggestion-denied`, a `chat_command` matching `/mv help ^` kicked with `command-denied`, an allowed `/list` command and tab completion staying connected, and the configured bypass player able to send blocked command/tab traffic without a kick. `/aps violations` showed both checks with no secret command argument; `/aps status` reported 2 payload violations; `alerts-history.log` contained exactly two rule alerts and no player command text; only those two kick alerts were delivered. Both runs shut down cleanly with no plugin errors. The test used `alerts.cooldown-seconds: 0.0` so both alerts were delivered and recorded. This command-rule-only release did not re-run 26.x or Purpur and does not change packet, frame, VL, adaptive-rate, strike, proxy or alert-journal semantics from 2.26.0.

Version 2.28.0 adds builder/printer mode, closing comparison gap G3. On the final 2.28.0 build: **115 unit tests** and **24/24 live checks** — 12/12 on Paper 1.21.1 native and 12/12 on Paper 1.21.1 forced onto PacketEvents 2.15.1. Live test config shortened auto activation to 3 placements, idle exit to 2 s and `use-item` to burst 2 with `rate-multiplier: 4.0`. Each run verified initial builder status (zero active sessions), auto activation after a real `block_place` burst with an active-session status of 1 and `Use-item cap: 400%`, zero rate violations for the first six placements, a bounded overflow (the next 20 placements produced 16 rate violations while the client stayed connected because they fell in one VL episode), one `builder` alert containing the automatic placement text, idle expiry to zero active sessions after 2.2 s without placements, and a clean shutdown with no plugin errors. This builder-mode-only release did not re-run 26.x or Purpur; total-packet, frame, byte, payload and command limits were not relaxed.

Version 2.29.0 adds the Geyser/Floodgate Bedrock profile, closing comparison gap G4. On the final 2.29.0 build: **120 unit tests** and **28/28 live checks** — 14/14 on Paper 1.21.1 native and 14/14 on Paper 1.21.1 forced onto PacketEvents 2.15.1. Test config listed `AegisBedrock` explicitly, disabled builder mode, set `use-item` to burst 2 with effective rate 0.0001/s, and set the Bedrock multiplier to 4.0. Each run verified: initial status showed the Bedrock profile enabled, Floodgate detection enabled, API unavailable, 400% rate scale and zero active sessions; a regular Java client's six `block_place` packets left 4 rate violations (normal burst 2); a listed Bedrock client connected, showed `Active sessions: 1`, sent eight `block_place` packets with no additional rate violations (scaled burst 8), then ten more placements produced ten additional violations (14 total) while the client stayed connected in one VL episode. The active-session count returned to zero on disconnect, and both runs had clean shutdowns with no plugin errors. The explicit list path was live-tested; Floodgate API detection was compiled and fails closed when Floodgate is absent, but no real Geyser/Floodgate client was available. This profile-only release did not re-run 26.x or Purpur; other semantics are unchanged from 2.28.0.

Version 2.30.0 adds per-family Violation Level policies, closing comparison gap G2. On the final 2.30.0 build: **130 unit tests** and **22/22 live checks** — 11/11 on Paper 1.21.1 native and 11/11 on Paper 1.21.1 forced onto PacketEvents 2.15.1. The live config disabled builder mode, set `use-item` burst 2/rate 0.0001/s and added a `use-item` override with `weight: 2`, `min-vl: 2`, `max-vl: 4` and `punish-command: "say PUNISH %player% %check%"`. Each run verified: six real `block_place` packets produced four rate violations and a family level below `max-vl` (client stayed connected); after the episode interval, another placements burst reached `max-vl` and kicked with `packet-rate:use-item`; the configured punish command ran exactly as `say PUNISH PolicyProbe packet-rate:use-item`; `/aps status` counted five rate violations (the kick stopped further packet processing); `/aps violations` recorded the family kick; shutdowns were clean with no plugin errors. The live test covers weighted per-family VL, floor/threshold, episode timing and punish dispatch; `action: kick`, `enabled: false`, per-family decay and other families are unit-tested. This policy-only release did not re-run 26.x or Purpur; other semantics are unchanged from 2.29.0.

Version 2.31.0 adds the item/NBT decode guard, closing comparison gap G1. On the final 2.31.0 build (`AegisPacketShield-2.31.0.jar`, 369,490 bytes, SHA-256 `753a0034218125f0a5f2195a47b0038b83659f34b4a7f13291c1896ee60ce11c`): **148 unit tests** and **46/46 live checks** — 23/23 on Paper 1.21.1 native Netty and 23/23 on Paper 1.21.1 forced onto PacketEvents 2.15.1. Each live run verified legitimate creative-slot and window-click packets stayed connected; real oversized, deep-NBT, high-element, long-list, profile-property/byte, component-count and nested-item payloads kicked with the expected `item-*` checks; `/aps status` reported 9 structural violations and 3 policy denials after reloading through `creative` and `all`; `/aps violations` listed the checks; `creative` denied creative-slot but allowed a click; `all` denied both; shutdowns were clean with no Aegis plugin errors. The separate G1 corpus ran on this final jar against the same runtimes: guard-on rejected all 24 predecode-byte clients (`item-packet-bytes`) and all 12 structural-depth clients (`item-nbt-depth`), with native predecode p99 max 0.29/0.57 ms and structural p99 max 9.58/27.58 ms, and PacketEvents predecode p99 max 0.63/1.13 ms and structural p99 max 0.31/12.87 ms — all within the agreed p99 <= 50 ms and max <= 250 ms budget. The guard-off predecode baseline reached native p99 max 103.48/121.28 ms and PacketEvents p99 max 62.42/79.13 ms, showing the decoder work avoided by the pre-decode cap. This item-guard release did not re-run 26.x or Purpur live; Paper 26.4.1 decoder/component class shapes were inspected and their reflection paths unit-tested. See the [G1 latency report](benchmarks/results/2027-01-01-g1/report.md) for raw host-specific measurements and limitations.

### Honest limitations

- This is **application-layer (L7 / Minecraft) protection**. It cannot stop volumetric L3/L4 DDoS (UDP/SYN floods, link saturation). Use your host's firewall/scrubbing or a protected proxy for that.
- **Native Paper/Folia** rejects connections before Minecraft creates a decoder, validates compressed and declared decompressed frame sizes before zlib, checks decompressed frames before packet decoding, and places the item-packet raw cap/policy guard after decompression and immediately before the packet decoder. **PacketEvents mode** admits connections on the first inbound handshake packet, validates zlib frames before decompression on the supported compression paths, and checks packets after decompression, so rejected clients have already received a minimal Netty/Minecraft pipeline; its item raw cap/policy runs before Aegis constructs any item wrapper. It is not equivalent to a network firewall.
- **The item/NBT guard is a bounded structural defense, not a full NBT audit or item-content allowlist.** In the default `structural` policy, packets under `max-item-packet-bytes` still reach the vanilla/PacketEvents decoder before the recursive post-decode budgets run; raise the raw cap only after measuring latency, and use `creative`/`all` only when you accept their documented ghosting trade-offs. The guard inspects serverbound creative-slot and container-click item payloads; it does not inspect all outbound or plugin-defined item channels, and it is bypassed by `aegisps.bypass`/`bypass-players` like the rest of packet-guard. G1 live tests used Paper 1.21.1 native and forced PacketEvents 2.15.1; Paper 26.4.1 decoder/component class shapes were inspected and their accessor paths unit-tested, but 26.x and Purpur were not live-rerun for this release.
- **Arclight NeoForge hybrid is supported through PacketEvents compatibility mode only.** Native Netty injection targets Paper/Folia and is not used on Arclight. The tested stack is Arclight NeoForge 1.21.1-1.0.1 + NeoForge 21.1.192 + PacketEvents 2.15.1 + Aegis 2.31.0 with Create 6.0.6; the 11/11 smoke covered startup, real NeoForge client join, session binding, play-packet inspection, status commands and clean shutdown. The full G1 hostile item/NBT matrix and 26.x Arclight were not rerun, and a vanilla-only protocol client did not complete NeoForge configuration in this test; use a matching NeoForge client. PacketEvents must support the exact Arclight/NeoForge build.
- Packet payload checks in compatibility mode depend on PacketEvents wrappers and library support for that server version. A wrapper failure fails open with a rate-limited warning while packet-rate and packet-size limits stay active. Payload-check coverage on future server versions is best-effort until PacketEvents adds mappings.
- A distributed low-and-slow attack below configured thresholds looks like normal traffic to counters. Tune thresholds and keep upstream protection.
- Adaptive anti-bot is pressure-based, not a CAPTCHA or behavioural bot detector. A burst of legitimate reconnects can temporarily tighten limits for everyone; a botnet that stays below global thresholds can still look like normal traffic. Tune `min-rate-scale`, `saturation-points` and `recovery-seconds` on staging. Escalating-block history is persisted in `block-strikes.yml` and expires after `block-memory-seconds`; `max-strike-entries` evicts the oldest guard keys when the map/file is too large, and a manual unban clears a key. A hard crash before the next maintenance/shutdown flush can lose the newest strike update.
- Automatic IP blocks are bounded by `max-entries` so a distributed attack using many unique addresses cannot grow `blocked-ips.yml` without bound. Eviction removes the oldest automatic entries once the cap is exceeded (in batches to ~90%), which means an IP evicted by the cap is blocked again if it continues to attack; manual and permanent blocks are never evicted. Deleting or editing `blocked-ips.yml` manually is only safe while the server is stopped.
- Proxy-aware checks rely on the server's own forwarding implementation and begin at login; the plugin does not parse or verify Velocity/BungeeCord handshakes itself. Velocity modern forwarding is HMAC-verified by Paper, but BungeeCord legacy forwarding is unsigned, so firewall the backend and configure `proxy.trusted-proxies`. An empty trusted list accepts any TCP peer as a forwarding source. If forwarding is misconfigured or the client address equals the proxy peer, per-client IP checks stay disabled and `/aps status` reports zero resolved sessions.
- Legacy BungeeCord/Velocity proxies may replace backend kick messages with a generic "connection to backend encountered a problem" screen; the deny still happens and is counted in `proxyStatus().joinDenials()`.
- The comparative benchmark covers one Paper 1.21.11 build (Java 21, `position` movement load) and one Paper 26.4.1 build (Java 25, `look` movement load) on one shared host with synthetic offline-mode clients. It is not a universal throughput ranking, does not measure Folia/Spigot/Purpur performance, and does not include LPX unless a licensed official jar is supplied by the operator.
- Aggressive limits can affect heavy modded clients, Geyser/Bedrock players, schematic printers, large books/commands and shared-NAT groups. Test on staging and use `aegisps.bypass`/`bypass-players` (packet guard only) or `connection-guard.whitelist` (only for addresses you control).
- `connection-guard.whitelist` bypasses connection limits and attack mode; the blacklist still has priority over the whitelist. IP auto-blocks affect everyone behind the same NAT; `block-on-packet-violation` is off by default.
- Not an anti-cheat and not a replacement for auditing item/NBT exploits or server permissions.
- The API's in-memory violation history holds the latest **256** content-free packet/frame/compression violations (newest first); it is not the full alerts database and is not persisted across restarts.
- **Alert history and webhook delivery are best-effort.** History is persisted asynchronously: a hard crash before the writer drains its bounded queue can lose the newest entry, and if the file writer queue fills under extreme alert volume, disk writes drop while the in-memory newest records remain. The default 14-day/5000-entry history stores generated player/IP/check/detail metadata; disable `alerts.history.enabled` or shorten retention where that is not acceptable. The webhook queue holds at most 64 notifications; a prolonged outage drops alerts instead of blocking, retries only connection errors/429/5xx up to three attempts, has no custom proxy setting, and provides no guaranteed delivery. Never share the webhook URL — it is a credential; logs intentionally omit it.
- **Command and tab-completion rules are literal text policy, not an anti-cheat or a sandbox for plugin permissions.** A matched rule drops the packet and kicks immediately. Added broad patterns (for example single-slash `/to `, `/calc `, `/execute` or short substrings) can hit legitimate commands or tab completion; review custom rules on staging and use `aegisps.bypass`/`bypass-players` only for trusted operators. Defaults intentionally exclude those broad patterns, so they are not a complete copy of any third-party config. Normalization collapses command whitespace, adds a missing leading slash and lower-cases both command and tab text; tab rules preserve trailing spaces. Violations record the matched rule, not the submitted command text.
- **Builder/printer mode is a bounded relaxation of the `use-item` bucket only, not a bypass.** It does not increase total-packet, frame, byte, payload, command/tab or global limits, and adaptive pressure still scales it down. Auto-detection can be triggered by a malicious builder, giving that session the configured `rate-multiplier` on placement packets for the idle window; keep the multiplier modest, lower it, or set `auto-detect: false` and grant `aegisps.builder` manually. `aegisps.builder` is not a child of `aegisps.admin`; grant it explicitly. Builder state is per-session and in-memory; a reconnect needs the permission or a new placement burst.
- **Bedrock profile detection and scaling are best-effort.** Floodgate lookup relies on its optional API; if Floodgate is absent, unloaded or its API changes, detection fails closed to the normal Java profile, and the explicit `players` list can be used instead. The profile scales only per-session frame/byte/packet-family budgets, including the builder bucket; it does not scale payload, command or hard size limits, pre-login admission, IP/global limits or attack mode. A Bedrock attacker still receives a bounded multiplier, not a bypass. Names in `players` are matched case-insensitively and apply to any player using that name, so grant them carefully.
- **Per-family VL policy is a behavior change from 2.29.0.** Rate families no longer share one session counter; each family has its own episode-gated level, so mixed-family events do not sum toward one threshold. `family-policies` are admin-authored security policy: `enabled: false` removes that rate bucket, `action: kick` disconnects on the first excess, and `punish-command` executes as console with `%player%`/`%check%` (never player detail or chat). Validate custom policy and punish commands on staging; a bad punish command can affect players beyond the security check. `violation-level.enabled: false` restores immediate kicks for all enabled rate policies.
- **Pre-zlib detection depends on the compression setup path.** Paper/Folia expose the compression event; Spigot/Bukkit are handled through PacketEvents' outbound `SET_COMPRESSION` event. If a custom fork changes either path, the post-decompression frame guard stays active but the pre-zlib guard may not install; verify custom forks.
- Native mode is tested on Paper 1.21.1, 1.21.4, 1.21.8, 1.21.11, 26.1.2 and 26.2–26.4.1, and on Folia 1.21.11, 26.1.2, 26.2 and 26.3. Compatibility mode is tested on Purpur 26.2–26.4.1 and Spigot 26.2, 26.3 and 26.4.1, plus forced PacketEvents on Paper 26.4/26.4.1. On 26.2–26.4.1, live checks cover startup/API, real joins and the payload/rate suite above; pre-zlib hostile frames were live-validated on four representative 26.x builds (Paper 26.4.1, Folia 26.3, Purpur 26.4, Spigot 26.3) in 2.10.1. The earlier broader suite through 26.1.2 still covers payload boundaries that the 26.x wire codec rejects before AegisPacketShield sees them. No Folia 26.4 build and no distinct Spigot 26.4 build were available; other Bukkit-based forks were not tested. PacketEvents 2.15.1 reports 26.4.1 unsupported, so all 26.4.1 compatibility results are best-effort observations until PacketEvents adds support. Other Paper/Folia versions attempt native in `auto` mode and fall back to PacketEvents if it is installed; Spigot/Purpur/Bukkit-based cores always use the compatibility runtime. Packet guards on untested versions are best-effort until validated.

## Comparative benchmarks

Version 2.7.0 added a reproducible **Paper 1.21.11** benchmark harness. Version 2.12.0 adds a **Paper 26.4.1** profile using Java 25 and an isolated 26.x test-only protocol client; protection runtime logic is unchanged from 2.11.0. See the [benchmark guide](benchmarks/README.md) for the methodology, probes, commands and limitations, and the two committed baseline reports with raw `results.json` data: [Paper 1.21.11](benchmarks/results/2026-12-28-paper-1.21.11/report.md) and [Paper 26.4.1](benchmarks/results/2026-12-28-paper-26.4.1/report.md). Version 2.31.0 adds a separate G1 item/NBT decoder corpus and event-loop latency probe; see the [G1 corpus guide](benchmarks/g1/README.md) and its [latency report](benchmarks/results/2027-01-01-g1/report.md).

### Paper 1.21.11 baseline (2.7.0)

Paper 1.21.11 build 133, Java 21, 12 logical processors (i5-12400F), 32 GiB RAM, AegisPacketShield 2.7.0 with its bundled default config, `-Xms1G -Xmx2G`, three fresh-server rounds per label. The load generator runs on the same host; movement load uses `position` packets. Values below are medians; the report contains min–max and GC data.

| Scenario | Vanilla Paper | AegisPacketShield 2.7.0 |
|---|---|---|
| **Legitimate load:** 8 clients, 20 movement packets/s each for 10 s | 8/8 online, 0 disconnected, tick avg 2.60 ms / p95 4.54 ms, CPU 50.2% of one core | 8/8 online, 0 disconnected, tick avg 2.41 ms / p95 4.34 ms, CPU 41.4% of one core |
| **Packet flood:** 8 clients, 500 movement packets/s each for 4 s | 0 disconnected, 10,280 packets written, tick avg 2.68 ms / p95 4.90 ms, CPU 81.0% | **8/8 disconnected**, 1,490 packets written, tick avg 10.38 ms / p95 5.40 ms, CPU 47.6% |
| **Handshake flood:** 2,000 raw TCP connections, concurrency 200 | 2,000 open after 150 ms grace, 0 closed early, tick avg 0.98 ms / p95 1.47 ms, CPU 60.4% | **1,337 closed before grace** (66.9%), 663 open, tick avg 1.02 ms / p95 2.37 ms, CPU 69.3% |
| **Mass disconnect control:** 8 clients leave together with no violation | tick max 687.9 ms, 1 tick over 50 ms | tick max 646.6 ms, 1 tick over 50 ms |

The **mass disconnect control** explains the one large tick (≈682 ms) in Aegis packet-flood: vanilla Paper shows the same one-off cleanup spike when eight clients leave together without any violation. The guard's packet-flood cost is better seen in p95 (5.40 ms vs 4.90 ms), the eight disconnects, the reduced packet stream that reaches the server and lower CPU during the storm; the single max tick is Paper disconnect cleanup, not packet inspection. Legitimate-load differences are within run-to-run noise in this small single-host run. Handshake rejection costs more server CPU per attempt than vanilla's accept-and-hold path, but closes two thirds of the connections before the grace point and keeps TPS near 20.

### Paper 26.4.1 baseline (2.12.0)

Paper 26.4.1 build 93, Java 25.0.5.1, the same 12-logical-processor host, AegisPacketShield 2.12.0 with its bundled default config, `-Xms1G -Xmx2G`, three fresh-server rounds per label, **24/24 runs completed**. Movement load uses rotation-only `look` packets: Minecraft 26.x rejects a second position packet in the same tick (including on vanilla with no plugins), so the 26.x profile uses `look` instead of `position`; compare metrics within this report, not raw movement-packet counts across profiles.

| Scenario | Vanilla Paper 26.4.1 | AegisPacketShield 2.12.0 |
|---|---|---|
| **Legitimate load:** 8 clients, 20 movement packets/s each for 10 s | 8/8 online, 0 disconnected, tick avg 2.27 ms / p95 4.18 ms, CPU 32.6% | 8/8 online, 0 disconnected, tick avg 2.16 ms / p95 3.94 ms, CPU 30.5% |
| **Packet flood:** 8 clients, 500 movement packets/s each for 4 s | 0 disconnected, 10,240 packets written, tick avg 2.79 ms / p95 4.47 ms, CPU 56.1% | **8/8 disconnected**, 760 packets written, tick avg 2.31 ms / p95 3.82 ms, CPU 23.1% |
| **Handshake flood:** 2,000 raw TCP connections, concurrency 200 | 2,000 open after 150 ms grace, 0 closed early, tick avg 0.99 ms / p95 1.35 ms, CPU 62.7% | **1,345 closed before grace** (67.2%), 655 open, tick avg 1.14 ms / p95 3.14 ms, CPU 65.4% |
| **Mass disconnect control:** 8 clients leave together with no violation | tick max 70.2 ms, 1 tick over 50 ms | tick max 72.9 ms, 1 tick over 50 ms |

In the 26.4.1 packet-flood run, Aegis shows one ~75 ms tick (p99/max 75.3 ms) and the mass-disconnect control shows the same class of cleanup spike (70.2 ms vanilla, 72.9 ms Aegis); the guard's benefit is the eight disconnects, 760 packets written instead of 10,240 and 23.1% CPU instead of 56.1%, with lower p95 tick time. Legitimate load stayed at 8/8 online with no disconnects and differences within run-to-run noise. The handshake flood closed two thirds of connections before the 150 ms grace point and kept TPS at ~20, at a modest CPU cost over vanilla's accept-and-hold path.

**LPX comparator status:** the committed baseline does **not** include LPX AntiPacketExploit. LPX is a paid BuiltByBit resource (<https://builtbybit.com/resources/lpx-antipacketexploit.15709/>); this repository never downloads, decompiles or redistributes it or uses leaked/mirrored builds. The harness accepts a legally licensed official jar via `--lpx-jar` / `run.ps1 -LpxJar`, records its SHA-256 and adds an LPX column when supplied. Without such a jar, no LPX performance claim is made.

For a feature-by-feature comparison against LPX's public description and linked public config — including where Aegis leads, which gaps remain, and a prioritized closure plan — see [LPX_COMPARISON.md](LPX_COMPARISON.md).

The current pause/resume checklist after 2.27.0 is in [NEXT_STEPS.md](NEXT_STEPS.md).

These measurements are host-specific synthetic load, not a universal ranking. They cover one Paper build per profile on one shared host with synthetic offline clients; Folia, Spigot/Purpur, other Paper versions and tuned configs are outside this performance matrix.

## Privacy and logs

`/aps debug` writes only time, username, IP guard key, packet class/type and content-free metadata (sizes) to `plugins/AegisPacketShield/logs/packet-debug-YYYY-MM-DD.log`; chat, command and book text is never recorded. Each activation is capped by `debug-log-max-packets` (5000) and the writer has a bounded queue so disk stalls cannot block Netty threads. Delete old log files when no longer needed. Persistent `blocked-ips.yml` and `block-strikes.yml` contain IP guard keys, block reasons/timestamps, an automatic-block flag and escalating strike timestamps; they contain no chat, command or player-content data. `alerts-history.log` adds retained generated alerts (player/guard-key/check/detail metadata) for 14 days by default; set `alerts.history.enabled: false` and a shorter `retention-days` if that retention is not appropriate for your server. Command and tab-rule violations record only the configured rule that matched, not the submitted command text. The webhook URL is a credential and must not be shared; the plugin never prints it.

## Building from source

Requirements: JDK 21 and Maven 3.9+.

```powershell
git clone https://github.com/YaroslavPetrushenko/AegisPacketShield.git
cd AegisPacketShield
mvn clean verify
```

Output: `target/AegisPacketShield-2.31.0.jar`. The build uses Paper API 1.21.1, Netty and PacketEvents API 2.15.1 as `provided` dependencies; nothing is shaded, so the jar stays small. At runtime, the native mode needs only Paper/Folia; compatibility mode needs the PacketEvents plugin.

Unit tests (**148**) cover the token bucket (bursts, refill, fractional rates, multi-permit, concurrency and reconfiguration), RateViolationLevel weighted/floor episode gating, accumulation/decay/reset, independent per-family VL state, action kick/disabled/global-off, per-family policy defaults/overrides/unknown-key/range/min-max validation, punish placeholder expansion, command/tab rule normalization and matching, narrow details without command payload, builder-mode auto-detection threshold/window/idle/refresh math, manual permission and disabled/auto-off modes, builder-cap budget and adaptive scaling, BuilderStatus validation, Bedrock-profile defaults/legacy fallback/normalization/range rejection, BedrockStatus validation, config defaults/legacy fallback/range validation, IPv4/IPv6 grouping, trusted proxy IP/CIDR ranges, forwarded-address resolution, strict config validation including `proxy`, `anti-bot`, `violation-level`, `command-rules`, `builder-mode`, `bedrock-profile`, `item-guard` and alert webhook/history defaults and fallback, duration parsing/formatting, nested packet classification, legacy and 26.x packet accessors (command suggestion, sign lines, container clicks, structure/jigsaw, recipe/cookie fields), native brand-length decoding (both ByteBuf and byte[] payload data), structure/jigsaw/recipe/cookie payload validation in both runtimes, numeric 26.x recipe-id handling, legacy payload-limit config fallback, pre-zlib compression-header/size validation (including malformed VarInts and limit boundaries), the bounded violation-history ring buffer, persisted alert-history retention/cap/append/restart/escape round trips, webhook JSON sanitization/truncation, async HTTP delivery, 5xx retry, 4xx rejection and secret-safe logging, adaptive rate pressure/recovery, escalating-block policy, strike persistence/expiry/cap eviction/clear counts, snapshot ordering/expiry, StrikeInfo/StrikeStatus validation, automatic block cap eviction/persistence and stats, legacy automatic-flag inference, the automatic-block config default/range, BlocklistStatus validation and per-session adaptive budget reconfiguration. The 18 new G1 tests cover recursive item/component/NBT budgets, depth/element/list/profile boundaries, empty/count handling, cyclic and unreadable graphs, authlib record accessors, Paper 26.4.1 component map/field and `ItemStackTemplate` shapes, PacketInspector item integration and strict item-guard config validation. Live checks are described under [Security validation](#security-validation).

## Project layout

```text
AegisPacketShield/
├─ pom.xml
├─ README.md
├─ CHANGELOG.md
├─ SECURITY.md
├─ LPX_COMPARISON.md                # public-evidence comparison, gaps and closure plan
├─ NEXT_STEPS.md                    # pause/resume checklist after 2.27.0
├─ LICENSE
├─ assets/                         # icon, banner and gallery images
├─ benchmarks/                     # reproducible Paper benchmark harness, probe and results
├─ docs/API.md                     # public service API reference
├─ modrinth.md                     # Modrinth project body
├─ scripts/generate_assets.py      # reproducible Pillow asset generator
├─ .github/workflows/build.yml     # CI + jar artifact
└─ src/
   ├─ main/java/dev/aegisps/
   │  ├─ AegisPacketShieldPlugin.java   # common entry point
   │  ├─ NativeBootstrap.java           # Paper/Folia native runtime
   │  ├─ compat/                         # PacketEvents compatibility runtime
   │  ├─ antibot/                        # adaptive rate controller and escalating-block policy
   │  ├─ proxy/                         # trusted proxy resolution for forwarded client addresses
   │  ├─ api/, gui/                      # public service API and operator history GUI
   │  ├─ alert/, command/, config/, guard/, listener/, log/, network/, util/
   │  └─ resources/{plugin.yml,config.yml,messages.yml}
   └─ test/java/dev/aegisps/...
```

## Contributing and security reports

Open bugs/feature requests at <https://github.com/YaroslavPetrushenko/AegisPacketShield/issues>. Report vulnerabilities privately via GitHub Security Advisories. Pull requests are welcome; run `mvn clean verify` and keep user-facing text/comments in English. Include server core/version, Java version, full plugin list and relevant log lines in bug reports.

## License

All rights reserved — source-available, not open source. The code is public for viewing only; copying, modifying, or redistributing the source or builds requires prior written permission. Official compiled builds may be used on Minecraft servers. See [LICENSE](LICENSE). Releases published before this license change remain under MIT for those releases. PacketEvents is a separate GPL-3.0 project; it is not bundled in this repository's jar.
