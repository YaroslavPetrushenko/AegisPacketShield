# AegisPacketShield

**Application-layer anti-DDoS and packet-exploit protection for Minecraft 1.21.x and 26.x on Paper, Purpur, Folia, Spigot, Bukkit-based servers and Arclight NeoForge hybrid servers.**

AegisPacketShield blocks connection floods, packet spam and malformed payloads before they can hurt your server. Both runtimes enforce pre-zlib frame caps. On **Paper and Folia** it runs a fast, zero-dependency native Netty runtime. On **Spigot, Purpur, Bukkit-based servers and Arclight NeoForge hybrid** it uses a version-independent **PacketEvents** runtime — install PacketEvents 2.15.1+ for those cores. Paper/Folia can also force compatibility mode or fall back to it when PacketEvents is installed.

Behind **Velocity or BungeeCord**, it can use the server-forwarded real client IP for blocklists, per-IP session limits, packet auto-blocks and logs instead of treating every player as the proxy address.

It is an independent, modern alternative to classic packet guards such as LPX AntiPacketExploit — not a fork or copy. Source-available, not open source; see the license note below.

## Two runtimes, one jar

| | Native runtime | PacketEvents compatibility runtime |
|---|---|---|
| Server | Paper/Folia 1.21.x and 26.x (tested 1.21.1, 1.21.4, 1.21.8, 1.21.11, 26.1.2 and Paper 26.2–26.4.1 / Folia 26.2–26.3) | Spigot, Purpur, Bukkit-based cores and Arclight NeoForge hybrid on 1.21.x/26.x; optional fallback for Paper/Folia |
| Extra dependency | None | [PacketEvents](https://modrinth.com/plugin/packetevents) 2.15.1+ |
| Connection admission | Before Minecraft creates a decoder/player object | On the first inbound handshake packet |
| Packet guard | 34 rate families, payload and item/NBT checks via Paper/Folia internals | Same checks through version-independent PacketEvents wrappers |
| Item/NBT decode guard | Raw item-packet cap/policy before the decoder, then recursive item/component/NBT budgets | Raw cap/policy before Aegis item-wrapper decode, then the same recursive budgets |
| IP blocklist, whitelist, auto-block, adaptive anti-bot, proxy-aware IPs, attack mode, panic | Yes | Yes |

`runtime-mode: auto` picks native on Paper/Folia and PacketEvents elsewhere. A mode change requires a restart; most limiter/guard settings apply after `/aps reload`.

## Features

- **Connection guard:** per-IP and global handshake buckets, per-IP/global concurrent limits, IPv6 `/64` grouping, persistent blocklist/whitelist, automatic temporary IP blocks, overload-triggered attack mode and manual panic.
- **Adaptive anti-bot:** pressure tightens per-IP/per-session frame/byte/packet budgets in 5% steps down to `min-rate-scale`, then recovers after calm. Repeat auto-blocks escalate up to `max-block-seconds`; strike history persists in `block-strikes.yml`.
- **Proxy-aware client IPs:** behind Velocity modern/legacy or BungeeCord forwarding, logged-in players use the forwarded real IP for blocklist, per-IP limits, auto-blocks and logs. `proxy.trusted-proxies` restricts allowed TCP peers.
- **Frame/packet guard:** both runtimes enforce compressed/decompressed frame caps before zlib, then max frame size, per-session frame/byte rates and a server-wide budget. Native runs the second stage before packet decode; compatibility uses PacketEvents events.
- **Rate Violation Level (VL):** each rate family has an independent episode-gated VL. Excess packets/frames drop; a family VL rises at most once per `episode-seconds` by `weight` (with a `min-vl` floor), decays per `decay-seconds`, and kicks at `max-vl`. `family-policies` can override `enabled`, `action: drop|kick`, `weight`, `min-vl`, `max-vl`, timing and optional console `punish-command` (`%player%`/`%check%` only). Dropping is protection; kick is session hygiene.
- **Packet guard:** 34 configurable packet-family limits plus payload validation for chat, commands, tab-complete, custom payloads/client brand, container clicks, books, signs, command blocks, structure/jigsaw, recipe/cookie fields and more.
- **Item/NBT decode guard (G1):** pre-decode raw cap and policy (`structural` default, or opt-in `creative`/`all`), followed by recursive item depth/count, component count, NBT depth/elements, list/array and profile limits. `/aps status` shows `Item guard: enabled | Policy: ...` and counters; item checks appear in `/aps violations`.
- **Command and tab-completion rules:** editable anchored command prefixes and literal tab prefixes/substrings; case-insensitive normalized matching, immediate kick on a match (`command-denied` / `command-suggestion-denied`), bypass support, and rule-only details that never record submitted text.
- **Builder/printer and Bedrock profiles:** builder permission or bounded auto-detection multiplies only the per-session `use-item` bucket for an idle window; Floodgate-detected or explicitly listed Bedrock players can get a bounded per-session rate multiplier. Payload, command and hard-size limits stay active.
- **Operations:** `/aps status`, `/aps gui`, `/aps reload`, `/aps alerts`, `/aps alerts history`, `/aps banip`, `/aps unbanip`, `/aps listips`, `/aps strikes`, `/aps violations`, `/aps why`, `/aps debug`, `/aps panic`; persisted alert history, optional Discord-compatible webhook, public API, read-only history/blocklist GUI and content-free debug logs.
- **Fail-closed config:** invalid config, a failed native hook, or missing PacketEvents on a compatibility server disables the plugin with a clear error instead of running unprotected.

## Compatibility matrix

| Core | 1.21.1 | 1.21.4 | 1.21.8 | 1.21.11 | 26.1.2 | Runtime |
|---|---|---|---|---|---|---|
| Paper | tested | tested | tested | tested | tested | Native Netty; no PacketEvents needed |
| Spigot | tested | via PacketEvents | via PacketEvents | tested | tested | PacketEvents |
| Folia | not tested | not tested | not tested | tested | tested | Native Netty on tested versions; PacketEvents fallback |
| Purpur | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | PacketEvents |
| Bukkit-based forks | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | PacketEvents |
| **Arclight NeoForge hybrid** | **tested (11/11 smoke, real NeoForge client)** | not tested | not tested | not tested | not tested | PacketEvents 2.15.1+; auto selects `packetevents-compat` |

Also tested: Paper 26.2–26.4.1 and Folia 26.2–26.3 (native), Purpur 26.2–26.4.1 and Spigot 26.2–26.4.1 (compatibility). PacketEvents 2.15.1 reports 26.4.1 unsupported even though the suite passed there; treat 26.4.1 compatibility as best-effort until PacketEvents lists it.

**Arclight NeoForge hybrid:** Arclight `NeoForge 1.21.1-1.0.1` (`arclight-1.21.1-1.0.1-8ec9529`, NeoForge 21.1.192) is supported through PacketEvents compatibility mode; native Netty is Paper/Folia-only. With Aegis 2.31.0, PacketEvents 2.15.1 and Create 6.0.6, **11/11** smoke checks passed: Aegis auto-selected `packetevents-compat`, PacketEvents 2.15.1 loaded, a real NeoForge client joined, the session bound (`Online: 1 | Active sessions: 1`), play packets were inspected (28 → 31), `/aps status` showed `Item guard: enabled | Policy: structural`, shutdown exited 0, and no Aegis/PacketEvents errors were logged (an unrelated PacketEvents update-check HTTP 403 was ignored). The smoke covered startup/lifecycle, real client join, session binding, play-packet inspection and clean shutdown; the full hostile G1 payload matrix was not rerun on Arclight. Use a matching NeoForge client; a vanilla-only protocol client did not complete NeoForge configuration in this test. Full details: [README](https://github.com/YaroslavPetrushenko/AegisPacketShield).

## Installation

### Paper/Folia 1.21.x and 26.x (zero dependencies)

1. Install Java 21 for 1.21.x or Java 25 for 26.x, and Paper/Folia 1.21.x/26.x.
2. Put `AegisPacketShield-2.31.0.jar` into `plugins/`.
3. Restart. Confirm `enabled in native-netty mode`.

### Spigot/Purpur/Bukkit-based 1.21.x and 26.x with PacketEvents

1. Install Java 21 (1.21.x) or Java 25 (26.x).
2. Put [PacketEvents 2.15.1+](https://modrinth.com/plugin/packetevents) into `plugins/` and start once to confirm it loads.
3. Put `AegisPacketShield-2.31.0.jar` into `plugins/` and restart.
4. Confirm `initialized the PacketEvents compatibility runtime` and `enabled in packetevents-compat mode`.

### Arclight NeoForge hybrid 1.21.1

1. Install Java 21 and a matching NeoForge client.
2. Put PacketEvents 2.15.1+ and `AegisPacketShield-2.31.0.jar` into `plugins/`.
3. Keep `runtime-mode: auto` (or set `packetevents`) and restart. The startup log must say `initialized the PacketEvents compatibility runtime on Arclight 1.21.1`; native Netty is not used on Arclight.
4. Confirm `aps status` shows the joined player/session and `Item guard: enabled | Policy: structural`.

If PacketEvents is missing on a server that needs it, Aegis disables itself and prints the exact requirement. PacketEvents must support your exact server/Arclight build.

## Commands and permissions

Main command `/aegisps` — aliases `/aps`, `/ag`.

| Command | Purpose | Permission |
|---|---|---|
| `/aps status` | TPS, sessions, protection state and counters | `aegisps.command.status` |
| `/aps gui` | Open the recent-violations and blocked-IPs GUI | `aegisps.command.status` |
| `/aps reload` | Reload `config.yml` and `messages.yml`; old settings stay on error | `aegisps.command.reload` |
| `/aps alerts` | Toggle security alerts for yourself | `aegisps.alerts` |
| `/aps alerts history [page]` | List persisted security alerts (8 per page, newest first) | `aegisps.command.status` |
| `/aps banip <ip> [duration\|perm] [reason]` | Block an IP and kick matching sessions | `aegisps.command.banip` |
| `/aps unbanip <ip>` / `/aps listips [page]` | Manage/inspect the IP blocklist | `aegisps.command.banip` |
| `/aps strikes [page]` | List active escalating-block strikes (highest strike count first) | `aegisps.command.status` |
| `/aps strikes clear [ip]` | Clear all or one IP's strike history without changing blocks | `aegisps.command.banip` |
| `/aps why <ip>` | Diagnose whitelist/block/strike/recent-violation state | `aegisps.command.status` |
| `/aps violations [page]` | List recent content-free violations (8 per page, newest first) | `aegisps.command.status` |
| `/aps debug <player> [seconds]` | Content-free packet log for one player; `0` disables | `aegisps.command.debug` |
| `/aps panic [on\|off] [seconds]` | Reject new non-whitelisted connections; `off` also clears attack mode | `aegisps.command.panic` |

`aegisps.admin` grants all of the above by default (OP). `aegisps.bypass` / `packet-guard.bypass-players` exempts a trusted player from packet guard only; connection and frame limits still apply. Full permissions, API and every config key are in the [README](https://github.com/YaroslavPetrushenko/AegisPacketShield#configuration).

## Defaults at a glance

All settings live in `config.yml` with English comments; every key is validated at load and invalid values are rejected with the exact YAML path. `/aps reload` applies validated `config.yml` and `messages.yml`; runtime-mode changes need a restart.

- global connections `2000`, per-IP `6`; per-IP handshakes `2/s` burst `4`; global `250/s` burst `500`;
- attack mode after `25` global handshake rejections or `500` frame drops in `10s`, lasting `30s`;
- max decompressed/compressed frame `512 KiB`; frames `100/s` burst `200`; bytes `512 KiB/s` burst `2 MiB`; total packets `150/s` burst `300`;
- item guard: `structural` policy, raw cap `65536` bytes, item depth `4`, items `1458`, components `128`, NBT depth `64`/elements `1800`, list/array `256`, profile properties `16`/bytes `8192`;
- per-family VL defaults: drop action, weight `1`, min-vl `1`, max-vl/kick-at `5`, episode `1s`, decay `30s`; override any rate family plus `total`, `frame-rate`, `frame-bytes` in `family-policies` (`enabled`, `action`, `weight`, `min-vl`, `max-vl`, `episode-seconds`, `decay-seconds`, `punish-command`);
- command/tab rules are conservative by default (`//calc`, `//eval`, `readtext`, `/pex promote`, Multiverse `^`/`<`, `/$`; tab prefixes `//to`/`//calc `; substrings `targetoffset`/`for(`/`^(`). `/execute`, generic `/promote`/`/demote`, single-slash `/to `/`/calc ` and `*.` are not defaults;
- builder mode enabled with permission `aegisps.builder` (not a child of `aegisps.admin`), auto-detect `true`, threshold `10` in `2s`, idle `30s`, use-item multiplier `4.0`; Bedrock profile enabled with Floodgate detection, `players: []`, multiplier `2.0` (1.0–5.0);
- IP auto-block after `8` violations in `60s`, lasting `300s` (`block-on-packet-violation` off by default); automatic entries capped at `50000`, oldest evicted in batches to ~90%, manual blocks never evicted; adaptive anti-bot tightens to `25%` under pressure and recovers over `30s`; repeat auto-blocks double up to `24h`, strikes expire after `24h` or a manual unban;
- `connection-guard.behind-proxy: false` by default; `proxy.use-forwarded-address: true` takes effect only behind a proxy; `proxy.trusted-proxies: []` means any trusted peer — set an explicit list on exposed backends;
- alert history enabled, retention `14` days / `5000` entries; `alerts.webhook-url` empty/disabled, accepts only absolute `http://`/`https://`; blocks, messages, strikes and alerts are stored in `plugins/AegisPacketShield/`.

### Heavy mods, Geyser or schematic printers

Aggressive limits can annoy modded clients, Bedrock/Geyser players or builders. Test on staging, raise the relevant `rate-limits`/`payload-limits`, and grant `aegisps.bypass` or add names to `bypass-players` (packet guard only). Use `connection-guard.whitelist` only for addresses you control. No universal modded-server preset is bundled yet; review `/aps violations` before relaxing limits broadly.

### Behind Velocity or BungeeCord

Keep volumetric DDoS protection, pre-login connection limits, attack mode and panic on the proxy/host, and configure the server's forwarding first (Velocity modern forwarding is recommended; BungeeCord legacy forwarding is unsigned and needs a firewalled backend). Then set:

```yaml
connection-guard:
  behind-proxy: true
proxy:
  use-forwarded-address: true
  trusted-proxies:
    - 127.0.0.1
    - 10.0.0.0/8
```

Pre-login admission, handshake limits, global connection caps, IP bans, attack mode and panic are skipped for the proxy peer so it is never treated as one client IP; frame/packet guards keep running. When the peer is trusted and the forwarded address differs, that real IP becomes the guard key after login for blocklist, per-IP session limits, packet auto-blocks and logs. Misconfigured forwarding leaves per-client IP checks disabled and `/aps status` reports zero resolved sessions.

## Validation

**Release 2.31.0:** **148 unit tests** pass (`mvn clean verify`); **46/46 live checks** pass — **23/23** on Paper 1.21.1 native Netty and **23/23** on Paper 1.21.1 forced onto PacketEvents 2.15.1. Live runs verified legitimate creative-slot/window-click packets stayed connected; oversized/deep-NBT/high-element/list/profile/components/nested-item payloads kicked with expected `item-*` checks; `/aps status` and `/aps violations` showed the counts; `creative` denied creative-slot but allowed a click; `all` denied both; clean shutdowns, no Aegis plugin errors.

- **Arclight NeoForge hybrid:** 11/11 smoke checks on the released jar with a real NeoForge client (see above).
- **G1 decoder corpus:** guard-on stayed within the agreed p99 <= 50 ms / max <= 250 ms budget and rejected all 24 predecode clients and 12 structural-depth clients with expected checks. Native guard-on p99/max: 0.29/0.57 ms predecode, 9.58/27.58 ms structural; PacketEvents: 0.63/1.13 ms and 0.31/12.87 ms. Guard-off predecode peak: native 103.48/121.28 ms, PacketEvents 62.42/79.13 ms.
- **Reproducible benchmarks:** [benchmark guide](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/benchmarks/README.md); [G1 report](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/benchmarks/results/2027-01-01-g1/report.md); Paper 1.21.11 baseline (legitimate 8×20 movement packets/s: 8/8 online, tick avg 2.41 ms Aegis vs 2.60 ms vanilla, CPU 41.4% vs 50.2%; packet flood: 8/8 disconnected and 1,490 vs 10,280 packets reaching server; handshake flood: 1,337/2,000 closed before 150 ms grace vs 0).
- **Full history and evidence:** [CHANGELOG](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/CHANGELOG.md), [SECURITY](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/SECURITY.md), [README validation](https://github.com/YaroslavPetrushenko/AegisPacketShield#validation-and-evidence). 2.31.0 did not rerun 26.x or Purpur live; Paper 26.4.1 decoder/component shapes were inspected and unit-tested.

## Honest scope: what this plugin does not do

- **Not an L3/L4 DDoS appliance or an anti-cheat.** It cannot stop UDP/SYN floods, link saturation, redstone lag machines, dupes or illegal creative items; use upstream scrubbing/firewall and server permissions.
- **PacketEvents mode is post-decode.** Connections are admitted on the first handshake; rejected clients already passed a minimal pipeline. Payload checks depend on PacketEvents wrappers: wrapper failures pass with a rate-limited warning while rate/size limits stay active. Pre-zlib detection depends on the Paper compression event or PacketEvents' outbound `SET_COMPRESSION`; custom forks may keep only the post-decompression guard.
- **Item/NBT guard is a bounded structural defense.** `structural` still decodes packets under `max-item-packet-bytes` before recursive checks; `creative`/`all` deny item packets before decode and can ghost items. It covers serverbound creative-slot/container-click items only, is bypassed with packet-guard bypass, and 26.x/Purpur were not live-rerun for G1.
- **Arclight NeoForge hybrid is compatibility-mode only and smoke-tested only.** Native Netty is Paper/Folia-only. The 11/11 smoke covered startup, join, session binding, play-packet inspection, status and clean shutdown on Arclight 1.21.1-1.0.1 + NeoForge 21.1.192 + Create 6.0.6; heavy hostile G1 payloads and 26.x Arclight were not tested. Use a matching NeoForge client.
- **Modded/Geyser/creative servers need tuning.** Aggressive rates, modded custom payloads, large NBT/books or schematic printers can trigger false kicks; test on staging and use bypass only for trusted players. There is no universal modded preset yet.
- **Adaptive anti-bot and auto-blocks are heuristic.** Legitimate reconnect bursts can tighten limits; low-and-slow traffic can stay below thresholds. Evicted/expired automatic blocks can re-block an IP that continues attacking; manual/permanent blocks are kept.
- **Per-family VL is a behavior change from 2.29.0.** Families no longer share one session counter; mixed-family events do not sum toward one threshold, while one lag burst still adds at most one weighted episode award. `family-policies` are privileged admin config; `enabled: false` removes a rate bucket, `action: kick` disconnects on first excess, and `punish-command` executes as console with only `%player%`/`%check%`.
- **Builder/Bedrock are bounded exceptions.** Builder mode multiplies only the per-session `use-item` bucket; automatic activation can be triggered by a malicious builder, and the permission is not a child of `aegisps.admin`. Floodgate lookup fails closed to normal Java limits if absent/changed; explicit `players` names match case-insensitively.
- **Command/tab rules are literal policy checks** and kick immediately; broad custom patterns can hit legitimate commands/tab completion. Test on staging.
- **Proxy support depends on server forwarding** and starts at login; the plugin does not verify Velocity/BungeeCord handshakes. Firewall the backend and configure trusted peers; misconfigured forwarding disables per-client IP checks.
- **Alerts/history/webhook are best-effort.** History writes are asynchronous with retention/entry caps; a hard crash can lose newest queued records. The webhook queue is bounded, retries connection/429/5xx only, has no custom proxy and makes no delivery guarantee; its URL is a credential and is never logged.
- **Platform evidence is scoped.** Native tests cover the Paper/Folia builds listed above; compatibility covers Spigot/Purpur and forced PacketEvents on Paper. Spigot/Folia 26.4 artifacts were unavailable; minor/other forks and 26.x Arclight were not individually tested. PacketEvents 2.15.1 reports 26.4.1 unsupported.
- **Comparative benchmarks are self-run** on shared hosts with synthetic clients and do not include LPX unless a licensed jar is supplied. Results are host-specific and not a universal throughput ranking.

## Links

- [Source code, full README and configuration reference](https://github.com/YaroslavPetrushenko/AegisPacketShield)
- [Changelog and validation history](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/CHANGELOG.md)
- [Security policy and hardening guidance](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/SECURITY.md)
- [Developer API](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/docs/API.md)
- [Benchmarks and reports](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/benchmarks/README.md)
- [Public-evidence LPX comparison](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/LPX_COMPARISON.md)
- [License (source-available, view-only)](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/LICENSE)

**License in plain terms:** source-available for security review, not open source. Official unmodified builds are free to use on your Minecraft server. The license restricts copying, modifying, redistributing, repackaging, reselling, or training ML models on the project; copying or distributing source/modified builds needs prior written permission. The restrictions are meant to prevent repackaging/resale, not to stop you reviewing or running Aegis. Earlier releases remain MIT for those copies.
