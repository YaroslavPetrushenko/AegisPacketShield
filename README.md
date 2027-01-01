# AegisPacketShield

[![Build](https://github.com/YaroslavPetrushenko/AegisPacketShield/actions/workflows/build.yml/badge.svg)](https://github.com/YaroslavPetrushenko/AegisPacketShield/actions/workflows/build.yml)
[![Modrinth](https://img.shields.io/modrinth/v/aegis-packet-shield?label=modrinth&logo=modrinth)](https://modrinth.com/plugin/aegis-packet-shield)
[![Downloads](https://img.shields.io/modrinth/dt/aegis-packet-shield?label=downloads&logo=modrinth)](https://modrinth.com/plugin/aegis-packet-shield)
[![License: Source-available (view-only)](https://img.shields.io/badge/license-Source--available%20(view--only)-blue)](LICENSE)

![AegisPacketShield banner](assets/banner.png)

**Application-layer anti-DDoS and packet-exploit protection for Minecraft 1.21.x and 26.x on Paper, Purpur, Folia, Spigot, Bukkit-based servers and Arclight NeoForge hybrid servers.**

AegisPacketShield rejects abusive connections, rate-limits packets, validates payloads, guards item/NBT decoding and keeps a persistent IP blocklist. Both runtimes enforce pre-zlib frame caps. **Paper and Folia** use the zero-dependency native Netty runtime; **Spigot, Purpur, Bukkit-based servers and Arclight NeoForge hybrid** use the PacketEvents compatibility runtime — install [PacketEvents](https://modrinth.com/plugin/packetevents) 2.15.1+ for those cores. Paper/Folia can also use compatibility mode with `runtime-mode: packetevents` or fall back to it when PacketEvents is installed.

AegisPacketShield is source-available, not open source; see [License](#license) and [LICENSE](LICENSE).

## What it does

- **Connection guard:** per-IP and global handshake buckets, per-IP/global concurrent limits, IPv6 `/64` grouping, persistent blocklist/whitelist, automatic temporary IP blocks with a separate cap that never evicts manual blocks, overload-triggered attack mode and manual panic mode.
- **Adaptive anti-bot:** global-bucket pressure tightens per-IP handshake and per-session frame/byte/total-packet/family budgets in 5% steps down to `min-rate-scale`, then recovers after calm. Repeat auto-blocks escalate by `escalation-multiplier` up to `max-block-seconds`; strike history persists in `block-strikes.yml`.
- **Proxy-aware client identity:** behind Velocity or BungeeCord, logged-in players use the server-forwarded real client IP for blocklists, per-IP limits, packet auto-blocks and logs. Optional `proxy.trusted-proxies` restricts which peers may supply forwarded addresses.
- **Frame/packet-size guard:** both runtimes check compressed and declared decompressed frame sizes before zlib, then enforce decompressed frame size, per-session frame/byte rates and a server-wide frame budget. Native mode does the second stage before packet decoding; compatibility mode uses PacketEvents events.
- **Packet guard:** 34 configurable packet-family rate limits and payload limits for chat, commands, suggestions, custom payloads/brand, container clicks, books, signs, command blocks, structure/jigsaw, recipes/cookies and more.
- **Per-family Violation Levels (VL):** each rate family has an independent episode-gated VL. Excess packets/frames are dropped; a family VL rises at most once per `episode-seconds` by `weight` (with a `min-vl` floor), decays by `decay-seconds`, and kicks at `max-vl`. Defaults: drop action, weight 1, min-vl 1, kick-at 5, episode 1 s, decay 30 s. `family-policies` can override `enabled`, `action: drop|kick`, `weight`, `min-vl`, `max-vl`, timing and a safe console `punish-command` (`%player%`, `%check%` only). Dropping is the protection; the kick threshold is session hygiene.
- **Item/NBT decode guard (G1):** pre-decode raw cap/policy plus recursive item depth/count, component count, NBT depth/elements, list/array and profile budgets. The default `structural` policy rejects over-budget packets without stripping legitimate items; opt-in `creative`/`all` policies deny item packets before decode and document their ghosting trade-offs. Details below.
- **Command and tab-completion rules:** editable anchored command prefixes and literal tab prefixes/substrings, case-insensitive with normalized command whitespace; a match kicks immediately and records only the matched rule, never the submitted command text.
- **Builder/printer and Bedrock profiles:** builder mode multiplies only the per-session `use-item` bucket for an idle window; Bedrock/Floodgate players can receive a bounded per-session rate multiplier. Payload, command and hard-size limits remain active in both.
- **Operations:** `/aps status`, `/aps gui`, `/aps reload`, `/aps alerts`, `/aps alerts history`, `/aps banip`, `/aps unbanip`, `/aps listips`, `/aps strikes`, `/aps violations`, `/aps why`, `/aps debug`, `/aps panic`; persisted alert history, optional Discord-compatible webhook, public API and a read-only history/blocklist GUI.
- **Fail-closed configuration:** invalid config, failed native hook, or missing PacketEvents on a compatibility server disables the plugin with a clear log message instead of running unprotected.
- **Small jar:** no shaded runtime dependencies; PacketEvents is a separate plugin when needed.

## Two runtimes, one jar

| | Native runtime | PacketEvents compatibility runtime |
|---|---|---|
| Server | Paper/Folia 1.21.x and 26.x (tested 1.21.1, 1.21.4, 1.21.8, 1.21.11, 26.1.2 and Paper 26.2–26.4.1 / Folia 26.2–26.3) | Spigot, Purpur, Bukkit-based servers and Arclight NeoForge hybrid on 1.21.x/26.x; optional fallback for Paper/Folia |
| Extra plugin | None | [PacketEvents](https://modrinth.com/plugin/packetevents) 2.15.1+ |
| How selected | `runtime-mode: auto` on Paper/Folia, or `native` | `runtime-mode: auto` on other cores, native fallback, or `packetevents` |
| Connection admission | Before Minecraft creates a decoder/player object | On the first inbound handshake packet, before login |
| Packet guard | 34 rate families, payload and item/NBT checks via Paper/Folia internals | Same checks through version-independent PacketEvents wrappers |
| Proxy/IP controls, attack mode, panic, API | Yes | Yes |

`runtime-mode: auto` is the default. A mode change requires a server restart; most limiter/guard settings apply after `/aps reload`.

## Compatibility matrix

| Server core | 1.21.1 | 1.21.4 | 1.21.8 | 1.21.11 | 26.1.2 | Runtime |
|---|---|---|---|---|---|---|
| Paper | ✅ tested | ✅ tested | ✅ tested | ✅ tested | ✅ tested | Native Netty; no PacketEvents needed |
| Spigot | ✅ tested | via PacketEvents | via PacketEvents | ✅ tested | ✅ tested | PacketEvents |
| Folia | not tested | not tested | not tested | ✅ tested | ✅ tested | Native Netty on tested versions; PacketEvents fallback |
| Purpur | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | PacketEvents |
| Bukkit-based forks | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | PacketEvents |
| **Arclight NeoForge hybrid** | **✅ tested (11/11 smoke, real NeoForge client)** | not tested | not tested | not tested | not tested | PacketEvents 2.15.1+; auto mode selects `packetevents-compat` |

Also tested on Paper 26.2–26.4.1 and Folia 26.2–26.3 (native), Purpur 26.2–26.4.1 and Spigot 26.2–26.4.1 (compatibility). PacketEvents 2.15.1 reports 26.4.1 unsupported even though the suite passed there; treat 26.4.1 compatibility as best-effort until PacketEvents lists it. Detail and per-version evidence are in [CHANGELOG.md](CHANGELOG.md) and [SECURITY.md](SECURITY.md).

### Arclight NeoForge hybrid (Bukkit/Spigot API + NeoForge)

Arclight **NeoForge 1.21.1-1.0.1** (`arclight-1.21.1-1.0.1-8ec9529`, NeoForge 21.1.192) is supported through the PacketEvents compatibility runtime; native Netty injection is Paper/Folia-only. The released 2.31.0 jar passed **11/11** smoke checks with PacketEvents 2.15.1 and Create 6.0.6: Arclight/NeoForge loaded, PacketEvents enabled, Aegis selected `packetevents-compat`, console `/aps status` and the `Item guard:` line worked, a real NeoForge client joined, the session bound (`Online: 1 | Active sessions: 1`), play packets were inspected (28 → 31), shutdown exited 0, and no Aegis/PacketEvents errors were logged (an unrelated PacketEvents update-check HTTP 403 was ignored). The smoke covered startup/lifecycle, real client join, session binding, play-packet inspection and shutdown; the full hostile G1 payload matrix was not rerun on Arclight. A vanilla-only protocol client did not complete NeoForge configuration in this test; use a matching NeoForge client.

## Installation

### Paper/Folia (recommended, zero dependencies)

1. Install Java 21 for 1.21.x or Java 25 for 26.x, and Paper/Folia 1.21.x/26.x.
2. Put `AegisPacketShield-2.31.0.jar` into `plugins/`.
3. Restart. Confirm `enabled in native-netty mode` in the console.

### Spigot/Purpur/Bukkit-based servers with PacketEvents

1. Install Java 21 (1.21.x) or Java 25 (26.x).
2. Put [PacketEvents 2.15.1+](https://modrinth.com/plugin/packetevents) into `plugins/` and start once to confirm it loads.
3. Put `AegisPacketShield-2.31.0.jar` into `plugins/` and restart.
4. Confirm `initialized the PacketEvents compatibility runtime` and `enabled in packetevents-compat mode`.

### Arclight NeoForge hybrid 1.21.1

1. Install Java 21 and a matching NeoForge client.
2. Put PacketEvents 2.15.1+ and `AegisPacketShield-2.31.0.jar` into `plugins/`.
3. Keep `runtime-mode: auto` (or set `packetevents`) and restart. The startup log must say `initialized the PacketEvents compatibility runtime on Arclight 1.21.1`; native Netty is not used on Arclight.
4. Confirm `aps status` shows the joined player/session and `Item guard: enabled | Policy: structural`.

If PacketEvents is absent on a server that needs it, Aegis disables itself and prints the exact requirement. PacketEvents must support your exact server/Arclight build.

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
| `/aps strikes [page]` | List active escalating-block strikes (highest strike count first) | `aegisps.command.status` |
| `/aps strikes clear [ip]` | Clear all or one IP's strike history without changing active IP blocks | `aegisps.command.banip` |
| `/aps why <ip>` | Diagnose whitelist/block/strike/recent-violation state for an IP or existing guard key | `aegisps.command.status` |
| `/aps violations [page]` | List recent in-memory content-free violations (8 per page, newest first) | `aegisps.command.status` |
| `/aps debug <player> [seconds]` | Content-free packet log for one player; `0` disables | `aegisps.command.debug` |
| `/aps panic [on\|off] [seconds]` | Reject new non-whitelisted connections; `off` also clears attack mode | `aegisps.command.panic` |

Durations: `30s`, `10m`, `2h`, `7d`, `2w`, combinations like `1h30m`, or `perm`/`permanent`/`forever`. Without a duration the ban is permanent. If the token after the IP is not a duration, it starts the reason. IPv6 is grouped by `connection-guard.ipv6-prefix-length` (`/64` default), so `banip 2001:db8:1:2::10 perm` blocks the whole `/64` group. `/aps violations` keeps the latest 256 content-free in-memory violations; `/aps alerts history` reads the persisted alert journal (8 per page). Clearing strike history never removes an IP from `blocked-ips.yml`.

## Permissions

| Permission | Purpose | Default |
|---|---|---|
| `aegisps.admin` | Parent of all command and alert permissions | OP |
| `aegisps.command.status` | `/aps status`, `gui`, `strikes [page]`, `violations`, `why` | false |
| `aegisps.command.reload` | `/aps reload` | false |
| `aegisps.command.banip` | `/aps banip`, `unbanip`, `listips`, `strikes clear [ip]` | false |
| `aegisps.command.debug` | `/aps debug` | false |
| `aegisps.command.panic` | `/aps panic` | false |
| `aegisps.alerts` | Receive and toggle alerts | OP |
| `aegisps.bypass` | Bypass packet guard (not connection/frame limits) | false |
| `aegisps.builder` | Enter builder/printer mode (relaxes only the per-session `use-item` bucket) | false |

## Configuration

All settings live in [config.yml](src/main/resources/config.yml) with English comments. Every key is validated at load; an invalid value rejects the file with the exact YAML path. `/aps reload` applies validated `config.yml` and `messages.yml`; on error the previous settings stay active. Changing `runtime-mode` requires a restart, and a restart is recommended after large security-policy changes.

Key defaults (see `config.yml` for every key and comment):

| Setting | Default | Meaning |
|---|---:|---|
| `runtime-mode` | `auto` | `auto`, `native` or `packetevents` (restart required to change) |
| `connection-guard.enabled` / `behind-proxy` | `true` / `false` | Admission limits; behind-proxy skips pre-login/IP control on the proxy peer and enables forwarded-IP post-login checks |
| `connection-guard.max-connections-per-ip` / `max-connections` | `6` / `2000` | Per-IP and global concurrent connections (`0` disables) |
| `connection-guard.handshake-rate-per-ip` / `handshake-burst-per-ip` | `2.0` / `4` | Per-IP handshake rate/burst |
| `proxy.use-forwarded-address` / `trusted-proxies` | `true` / `[]` | Use forwarded client IP after login; optional peer IP/CIDR allowlist |
| `attack-mode.activation-threshold` / `frame-drop-threshold` | `25` / `500` | Overload counts that enable attack mode |
| `anti-bot.enabled` / `adaptive-rate-limit` / `min-rate-scale` | `true` / `true` / `0.25` | Pressure-based budget tightening and floor |
| `frame-guard.max-frame-bytes` / `max-compressed-frame-bytes` | `524288` / `524288` | Decompressed and compressed frame caps (hard cap 2 MiB) |
| `frame-guard.frames-per-second` / `byte-burst` | `100.0` / `2097152` | Per-session frame rate and byte burst |
| `packet-guard.total.rate` / `burst` | `150.0` / `300` | Total packets per player |
| `packet-guard.violation-level.kick-at` / `episode-seconds` / `decay-seconds` | `5` / `1` / `30` | Global defaults for per-family VL behavior |
| `packet-guard.violation-level.family-policies.<family>` | `{}` | Optional per-family `enabled`, `action: drop|kick`, `weight`, `min-vl`, `max-vl`, timing, `punish-command` |
| `packet-guard.rate-limits.*` / `payload-limits.*` | see file | 34 per-family limits and field/payload limits |
| `packet-guard.item-guard.enabled` / `item-decoding-policy` | `true` / `structural` | Recursive item/NBT guard; `structural` (default, no stripping), `creative` or `all` predecode hard-deny policies |
| `packet-guard.item-guard.max-item-packet-bytes` | `65536` | Raw creative-slot/container-click packet cap before decode |
| `packet-guard.item-guard.max-item-depth` / `max-items-per-packet` / `max-components-per-item` | `4` / `1458` / `128` | Nested item depth, total non-empty items and patched components per item |
| `packet-guard.item-guard.max-nbt-depth` / `max-nbt-elements-per-packet` / `max-list-array-elements` | `64` / `1800` / `256` | Recursive NBT and list/array limits |
| `packet-guard.item-guard.max-profile-properties` / `max-profile-bytes` | `16` / `8192` | Profile component limits |
| `packet-guard.command-rules.*` | see file | Blocked command prefixes and tab-completion rules |
| `packet-guard.builder-mode.*` | `true` / `aegisps.builder` / `true` | Manual/auto builder mode; `place-threshold: 10`, `window-seconds: 2`, `idle-seconds: 30`, `rate-multiplier: 4.0` |
| `packet-guard.bedrock-profile.*` | `true` / `true` / `[]` / `2.0` | Floodgate detection/plugins and listed Bedrock names; per-session rate multiplier 1.0–5.0 |
| `alerts.cooldown-seconds` / `alerts.webhook-url` | `5.0` / `""` | Alert suppression window and optional Discord-compatible webhook |
| `alerts.history.enabled` / `retention-days` / `max-entries` | `true` / `14` / `5000` | Persisted generated alert history |

`rate` is packets per second and `burst` is immediate token capacity. Payload, command, oversized-frame and malformed pre-zlib violations bypass rate VL and kick immediately. `packet-guard.item-guard` checks are `item-packet-bytes`, `item-decode-policy`, `item-depth`, `item-count`, `item-components`, `item-nbt-depth`, `item-nbt-elements`, `item-list-elements`, `item-profile-properties`, `item-profile-bytes` and fail-closed `item-malformed`.

### Behavior notes

- **Item/NBT guard (G1):** native mode runs the pre-decode raw cap/policy after decompression and immediately before Paper/Folia's packet decoder; PacketEvents mode runs it before Aegis constructs an item wrapper. After decode, item stacks, nested items (`ItemStackTemplate` on newer Paper), components, NBT, lists/arrays and profiles are recursively budgeted. `structural` does not strip or rewrite items; `creative`/`all` deny packets before decode and may cause item ghosting. All item-guard keys are strictly validated; legacy configs without the section use safe `structural` defaults. `/aps status` shows `Item guard: enabled | Policy: ...` and counters; item checks appear in `/aps violations`.
- **Alerts/webhook:** generated alerts are stored in a bounded `alerts-history.log` (14 days / 5000 entries default); an optional `alerts.webhook-url` mirrors them asynchronously through a bounded queue with limited retries and no URL logging. History contains metadata only, never chat/command/book text.
- **Builder mode:** explicitly grant `aegisps.builder` or let auto-detection activate after 10 placements in 2 s; only the per-session `use-item` bucket is multiplied (4x default) for 30 s. Total/frame/byte/payload/command limits stay active; `/aps status` and `api.builderStatus()` show active sessions.
- **Bedrock profile:** Floodgate detection (optional API by reflection) or explicit `players` names get a per-session frame/byte/packet rate multiplier (default 2x). Pre-login/IP/global limits and payload/command/hard-size limits are unchanged.
- **Behind a proxy:** enable `connection-guard.behind-proxy` and configure the server's Velocity/BungeeCord forwarding; keep backend traffic firewalled to the proxy. Pre-login admission/handshake limits/attack mode/panic stay on the proxy or host.
- **Developer API:** `AegisPacketShieldApi` is registered as a Bukkit service for live metrics, violations, blocklist, strikes, builder/Bedrock/proxy/anti-bot status and block/unblock control. See [docs/API.md](docs/API.md) for methods, data types and threading.

## Validation and evidence

Current release **2.31.0**: **148 unit tests** pass in `mvn clean verify`; **46/46 live checks** pass — **23/23** on Paper 1.21.1 native Netty and **23/23** on Paper 1.21.1 forced onto PacketEvents 2.15.1. The live runs verified legitimate creative-slot/window-click packets stayed connected; oversized/deep-NBT/high-element/list/profile/components/nested-item payloads kicked with the expected `item-*` check; `/aps status` and `/aps violations` reflected 9 structural violations; `creative` policy denied creative-slot but allowed a click; `all` denied both; final `itemViolations=12`, `itemDecodeDenials=3`; shutdowns were clean with no Aegis plugin errors.

- **Arclight NeoForge hybrid:** 11/11 smoke checks on the released jar (see above).
- **G1 decoder corpus:** guard-on kept event-loop latency within the agreed p99 <= 50 ms / max <= 250 ms budget and rejected all 24 predecode clients and 12 structural clients with the expected checks. Native guard-on p99/max: 0.29/0.57 ms predecode, 9.58/27.58 ms structural; PacketEvents: 0.63/1.13 ms and 0.31/12.87 ms. Guard-off predecode reached native 103.48/121.28 ms and PacketEvents 62.42/79.13 ms. See the [G1 corpus report](benchmarks/results/2027-01-01-g1/report.md).
- **History:** per-version validation and changes since 2.0.0 are in [CHANGELOG.md](CHANGELOG.md); security-support details and hardening guidance are in [SECURITY.md](SECURITY.md); the public-evidence LPX comparison and gap plan are in [LPX_COMPARISON.md](LPX_COMPARISON.md).
- **Note:** 2.31.0 did not rerun 26.x or Purpur live; Paper 26.4.1 decoder/component class shapes were inspected and their reflection paths unit-tested. 26.2–26.4.1 and other core evidence is historical and listed in the changelog/matrix.

## Benchmarks

Reproducible harnesses, raw JSON and reports live in [benchmarks/](benchmarks/README.md). They are self-run on shared hosts with synthetic loopback clients, not independent certifications; LPX is included only if a legally licensed jar is supplied.

- **G1 decoder corpus** (final 2.31.0, Paper 1.21.1, Java 21): [native/PacketEvents guard-on vs guard-off report](benchmarks/results/2027-01-01-g1/report.md). Guard-on stayed under the p99/max budget; guard-off predecode peaked at 103.48/121.28 ms native and 62.42/79.13 ms PacketEvents.
- **Paper 1.21.11 load baseline** (2.7.0, Java 21; medians): legitimate load 8 clients × 20 movement packets/s: both 8/8 online, Aegis tick avg 2.41 ms vs vanilla 2.60 ms, CPU 41.4% vs 50.2%. Packet flood 8 clients × 500 packets/s: Aegis disconnected 8/8 and reduced packets reaching the server to 1,490 vs vanilla 10,280, p95 tick 5.40 ms vs 4.90 ms. Handshake flood of 2,000 raw TCP connections: Aegis closed 1,337 before the 150 ms grace vs vanilla 0; p95 tick 2.37 ms vs 1.47 ms. The one large packet-flood tick is Paper's mass-disconnect cleanup (≈682 ms), also present in the no-violation control. Full context: [report](benchmarks/results/2026-12-28-paper-1.21.11/report.md).
- **Paper 26.4.1 baseline** (2.12.0, Java 25, `look` movement load): [report](benchmarks/results/2026-12-28-paper-26.4.1/report.md).

## Honest limitations

- **Not an L3/L4 DDoS appliance or an anti-cheat.** It cannot stop UDP/SYN floods, link saturation, redstone lag machines, dupes or illegal creative items; use upstream scrubbing/firewall and server permissions.
- **Compatibility mode is post-decode.** PacketEvents mode admits connections on the first handshake packet; rejected clients already passed a minimal Minecraft/Netty pipeline. Payload checks depend on PacketEvents wrappers: wrapper failures pass through with a rate-limited warning while size/rate limits stay active. Native Paper/Folia rejects connections earlier and checks frames before decoding.
- **Item/NBT guard is a bounded structural defense, not a full item audit.** `structural` still decodes packets under `max-item-packet-bytes` before recursive checks; `creative`/`all` are opt-in predecode denies that can ghost items. It covers serverbound creative-slot/container-click items only, is bypassed by packet-guard bypass, and older/newer formats may change; test on staging. G1 live tests used Paper 1.21.1 native/forced PacketEvents; 26.x/Purpur were not live-rerun for G1.
- **Arclight NeoForge hybrid is compatibility-mode only.** Native Netty is Paper/Folia-only. The 11/11 smoke covered startup, real NeoForge client join, session binding, play-packet inspection, status and clean shutdown on Arclight 1.21.1-1.0.1 + NeoForge 21.1.192 + Create 6.0.6; it did not cover heavy hostile item/NBT payloads or 26.x Arclight. Use a matching NeoForge client; vanilla-only client configuration was not verified. PacketEvents must support the exact hybrid build.
- **Modded/Geyser/modded-item servers need tuning.** Aggressive packet rates, custom payloads, large NBT/books and schematic printers can trigger limits and cause false kicks. Test on staging, inspect `/aps violations` and use `aegisps.bypass` / `bypass-players` only for trusted operators (packet guard only). No universal modded preset is bundled yet.
- **Adaptive anti-bot and auto-blocks are heuristic.** Legitimate reconnect bursts can tighten budgets for everyone; distributed low-and-slow traffic can stay below thresholds. Auto-block expiration/cap eviction can unblock an IP that continues attacking; manual/permanent blocks are kept. Tune `anti-bot` and inspect `/aps status`.
- **Per-family VL is a behavior change from 2.29.0.** Families no longer share one session counter; mixed-family events do not sum toward one threshold, while a single-family lag burst still adds at most one weighted award per episode. `family-policies` are privileged admin config; `enabled: false` removes a rate bucket and `action: kick` disconnects on first excess. `violation-level.enabled: false` restores immediate rate kicks.
- **Builder and Bedrock profiles are bounded exceptions.** Builder mode multiplies only the session `use-item` bucket (automatic activation can be triggered by a malicious builder; set `auto-detect: false` if undesired); `aegisps.builder` is not a child of `aegisps.admin`. Bedrock lookup fails closed to normal Java limits if Floodgate is absent/changed; the explicit `players` list matches names case-insensitively.
- **Command/tab rules are literal policy checks.** Broad custom prefixes/substrings can affect legitimate commands/tab completion; defaults intentionally exclude `/execute`, generic `/promote`/`/demote`, single-slash `/to `/`/calc ` and `*.`. Rules kick immediately; test on staging.
- **Proxy support depends on server forwarding.** The plugin does not validate Velocity/BungeeCord handshakes; configure trusted peers/CIDR, firewall the backend, and keep pre-login protection on the proxy. Legacy BungeeCord forwarding is unsigned; legacy proxies may replace the backend kick screen with a generic disconnect message. Misconfigured forwarding leaves per-client IP checks disabled.
- **Alerts/history/webhook are best-effort.** History is written asynchronously through a bounded queue; a hard crash can lose the newest records. The webhook queue is bounded, retries connection errors/429/5xx only, has no custom proxy and makes no delivery guarantee. The webhook URL is a credential; logs omit it. Set `alerts.history.enabled: false` or shorten retention if metadata retention is unacceptable.
- **API histories are bounded and in-memory.** The violation ring holds the latest 256 content-free records and does not persist across restarts. Alert history is separate; block/strike files persist IP guard keys and reasons but no chat/command/book content.
- **Pre-zlib detection depends on the compression path.** Paper/Folia expose the compression event; other cores use PacketEvents' outbound `SET_COMPRESSION` event. Custom forks may keep only the post-decompression frame guard active.
- **Platform coverage is evidence-scoped.** Native tests cover Paper/Folia builds listed above; compatibility tests cover Spigot/Purpur and forced PacketEvents on Paper. Spigot 26.4 and Folia 26.4 artifacts were not available; other Bukkit forks and 26.x Arclight were not individually tested. PacketEvents 2.15.1 labels 26.4.1 unsupported.

## Privacy and logs

`/aps debug` writes only time, username, IP guard key, packet class/type and content-free metadata (sizes) to `plugins/AegisPacketShield/logs/packet-debug-YYYY-MM-DD.log`; chat, command and book text is never recorded. Each activation is capped by `debug-log-max-packets` (5000) and the writer has a bounded queue so disk stalls do not block Netty. Persistent `blocked-ips.yml` and `block-strikes.yml` contain IP guard keys, reasons/timestamps and strike state; `alerts-history.log` adds retained generated alerts (player/guard-key/check/detail metadata) for 14 days by default. Command/tab violations record only the matched rule, not the submitted text. The webhook URL is a credential and is never logged.

## Building from source

Requirements: JDK 21 and Maven 3.9+.

```bash
git clone https://github.com/YaroslavPetrushenko/AegisPacketShield.git
cd AegisPacketShield
mvn clean verify
```

Output: `target/AegisPacketShield-2.31.0.jar`. Build dependencies (Paper API 1.21.1, Netty, PacketEvents API 2.15.1) are `provided`; nothing is shaded. Native mode needs only Paper/Folia; compatibility mode needs the PacketEvents plugin.

**148 unit tests** cover token buckets, rate/VL state and policies, command/tab rules, builder/Bedrock/proxy/anti-bot/strike/alert logic, payload validators, pre-zlib checks, recursive item/NBT budgets and 26.x accessor/component shapes. Live evidence and exact scope are above and in [CHANGELOG.md](CHANGELOG.md).

## Contributing and security reports

Open bugs/feature requests at <https://github.com/YaroslavPetrushenko/AegisPacketShield/issues>. Report vulnerabilities privately via GitHub Security Advisories. Pull requests are welcome; run `mvn clean verify` and keep user-facing text/comments in English. Include server core/version, Java version, plugin list and relevant log lines in bug reports.

## License

**Source-available for security review — not open source.** The code and documentation are public so server administrators and researchers can inspect how the protection works and reproduce its tests. Official unmodified builds may be used on your Minecraft server. The license restricts copying, modifying, redistributing, repackaging, reselling, or using the project to train machine-learning models; copying or distributing source/modified builds requires prior written permission. The restrictions exist to prevent repackaging/resale and protect the project, not to stop you from reviewing or running Aegis. See [LICENSE](LICENSE). Releases published before the license change remain MIT for those releases. PacketEvents is a separate GPL-3.0 project, not bundled in this jar.
