# AegisPacketShield

**Application-layer anti-DDoS and packet-exploit protection for Minecraft 1.21.x and 26.1.x on Paper, Purpur, Spigot and Bukkit-based servers.**

![AegisPacketShield banner](https://raw.githubusercontent.com/YaroslavPetrushenko/AegisPacketShield/main/assets/banner.png)

AegisPacketShield blocks connection floods, packet spam and malformed payloads before they can hurt your server. On **Paper 1.21.1** it runs a fast, zero-dependency native Netty runtime. On **Paper 1.21.4–1.21.11 and 26.1.2, plus Purpur, Spigot and Bukkit-based servers on 1.21.x/26.1.2**, it uses a version-independent **PacketEvents** runtime. Install PacketEvents 2.15.1+ alongside it for those servers.

It is an independent, modern alternative to classic packet guards such as LPX AntiPacketExploit — not a fork or copy.

## Two runtimes, one jar

| | Native runtime | PacketEvents runtime |
|---|---|---|
| Server | Paper 1.21.1 | Paper/Purpur/Spigot/Bukkit-based cores on 1.21.x and 26.x (26.1.2 tested; 26.2+ untested) |
| Extra dependency | None | [PacketEvents](https://modrinth.com/plugin/packetevents) 2.15.1+ |
| Connection admission | Before Minecraft creates a decoder/player object | On the first inbound handshake packet |
| Packet size/rate guard | Before packet decoding, after decompression | On inbound packets via PacketEvents |
| 34 packet-family limits + payload checks | Paper 1.21.1 internals | Version-independent PacketEvents wrappers |
| IP blocklist, whitelist, auto-block, attack mode, panic | Yes | Yes |

Set `runtime-mode` in `config.yml`: `auto` (default), `native` or `packetevents`. `auto` picks native on Paper 1.21.1 and PacketEvents everywhere else. If native setup fails on Paper 1.21.1 and PacketEvents is installed, it falls back automatically; otherwise the plugin disables itself with a clear error.

## Features

- **Connection guard:** per-IP and global handshake buckets, per-IP/global concurrent limits, IPv6 `/64` grouping, persistent blocklist/whitelist, automatic temporary IP blocks, overload-triggered attack mode and manual panic.
- **Packet/frame guard:** max packet/frame size, per-session frame and byte rate, server-wide budget, and an immediate overload signal.
- **Packet guard:** 34 configurable packet-family limits plus payload validation for chat, commands, tab-complete, custom payloads, client brand, container clicks, books, signs, command blocks and more.
- **Operations:** `/aps status`, `/aps reload`, `/aps alerts`, `/aps banip`, `/aps unbanip`, `/aps listips`, `/aps debug`, `/aps panic`; rate-limited staff alerts and a content-free debug log.
- **Fail-closed startup:** invalid config, failed native hook, or missing PacketEvents on a compatibility server disables the plugin with an explanatory log message.

## Compatibility matrix

| Core | 1.21.1 | 1.21.4 | 1.21.8 | 1.21.11 | 26.1.2 | Runtime |
|---|---|---|---|---|---|---|
| Paper | tested | tested | tested | tested | tested | Native on 1.21.1; PacketEvents on newer versions |
| Spigot | tested | via PacketEvents | via PacketEvents | tested | tested | PacketEvents |
| Purpur | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | PacketEvents |
| Bukkit-based forks | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | PacketEvents |

**Automated smoke coverage (PacketEvents 2.15.1):** startup, lifecycle, real protocol join, payload kick, handshake-flood auto-block, unban, status and reload on Paper 1.21.1 native (11/11), Paper 1.21.1 with PacketEvents (12/12), Paper 1.21.4/1.21.8/1.21.11 (12/12 each), Paper 26.1.2 with Java 25 (12/12), Spigot 1.21.1/1.21.11 (12/12 each) and Spigot 26.1.2 with Java 25 (12/12). A dedicated PacketEvents payload suite passed 10/10 on Paper 1.21.11, Paper 26.1.2, Spigot 1.21.11 and Spigot 26.1.2. Folia is not supported. 26.2–26.4 are outside the live test matrix; Paper 26.4 with Java 25 passed a startup/enable smoke test only.

## Installation

### Paper 1.21.1 (zero dependencies)

1. Install Paper 1.21.1 and Java 21.
2. Put `AegisPacketShield-2.0.0.jar` into `plugins/`.
3. Restart. Check the console for `enabled in native-paper mode`.

### Paper/Purpur/Spigot 1.21.x and 26.1.2 with PacketEvents

1. Install Java 21 (1.21.x) or Java 25 (26.1.2) and your server core.
2. Put [PacketEvents 2.15.1+](https://modrinth.com/plugin/packetevents) into `plugins/`.
3. Put `AegisPacketShield-2.0.0.jar` into `plugins/` and restart.
4. Confirm the console reports `enabled in packetevents-compat mode`.

If PacketEvents is absent on a server that needs it, AegisPacketShield disables itself and prints the exact requirement.

Paper 26.1.2 and Spigot 26.1.2 were validated with Java 25 and PacketEvents 2.15.1. PacketEvents must also support your exact server build.

## Commands

Main command `/aegisps` — aliases `/aps`, `/ag`.

| Command | Purpose | Permission |
|---|---|---|
| `/aps status` | TPS, sessions, protection state and counters | `aegisps.command.status` |
| `/aps reload` | Reload config and messages | `aegisps.command.reload` |
| `/aps alerts` | Toggle alerts for yourself | `aegisps.alerts` |
| `/aps banip <ip> [duration\|perm] [reason]` | Block an IP and kick matching sessions | `aegisps.command.banip` |
| `/aps unbanip <ip>` / `/aps listips [page]` | Manage/inspect the IP blocklist | `aegisps.command.banip` |
| `/aps debug <player> [seconds]` | Content-free packet log for one player | `aegisps.command.debug` |
| `/aps panic [on\|off] [seconds]` | Reject new non-whitelisted connections; `off` also clears attack mode | `aegisps.command.panic` |

`aegisps.admin` grants all of the above by default (OP). `aegisps.bypass` (or `packet-guard.bypass-players`) exempts a trusted player from packet guard only; connection and frame limits still apply.

## Defaults that work out of the box

- global concurrent connections `2000`; per-IP `6`;
- per-IP handshakes `2/s`, burst `4`; global `250/s`, burst `500`;
- attack mode after `25` global handshake rejections or `500` frame drops in `10s`, lasting `30s`;
- max packet/frame `512 KiB`; frames `100/s`, burst `200`; bytes `512 KiB/s`, burst `2 MiB`;
- total packets `150/s`, burst `300`;
- IP auto-block after `8` violations in `60s`, lasting `300s` (`block-on-packet-violation` is off by default);
- IP blocklist/whitelist and messages are stored in `plugins/AegisPacketShield/`.

Full comments and tuning guidance are in the [README](https://github.com/YaroslavPetrushenko/AegisPacketShield#configuration) and [config.yml](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/src/main/resources/config.yml).

### Heavy mods, Geyser or schematic printers

Aggressive limits can annoy modded clients, Bedrock/Geyser players or builders. Test on staging, raise the relevant `rate-limits`/`payload-limits`, and grant `aegisps.bypass` or add names to `bypass-players` (packet guard only). Use `connection-guard.whitelist` only for addresses you control.

### Behind Velocity or BungeeCord

Set `connection-guard.behind-proxy: true`. The plugin sees the proxy's address, so IP-based admission, IP bans and panic are skipped; packet/frame guards keep working. Keep volumetric DDoS protection and connection limits on the proxy/host.

## Red-team tested

The native Paper 1.21.1 runtime was attacked as an external client on Paper 1.21.1 build 133:

- **28/28 network checks** — single-IP burst auto-block, slowloris, malformed/state-confused connections, a 700-source distributed handshake flood (attack mode activated, TPS stayed 20.00, working set grew about 3 MB), automatic recovery and IP-ban persistence across restart.
- **23/23 in-game protocol checks** — exact boundary tests for rename, brand, custom payload, books, command blocks, commands, tab-complete and container clicks; seven rate-limit families; 12-bot legitimate-rate mixed load with no false kicks.
- Red-team testing found and fixed two real bugs (nested movement-packet classification and the client-brand length limit). Both fixes are in 2.0.0 with regression tests.

Version 2.0.0 adds the PacketEvents compatibility runtime and passed live smoke tests across Paper 1.21.1 (native and PacketEvents), Paper 1.21.4, 1.21.8, 1.21.11 and 26.1.2, plus Spigot 1.21.1, 1.21.11 and 26.1.2. Dedicated PacketEvents payload suites passed 10/10 on Paper 1.21.11, Paper 26.1.2, Spigot 1.21.11 and Spigot 26.1.2.

Read the [full validation and setup guide](https://github.com/YaroslavPetrushenko/AegisPacketShield#security-validation).

## Honest scope: what this plugin does not do

- **It is not an L3/L4 DDoS mitigation appliance.** It cannot stop UDP floods, SYN floods or link saturation. Use host firewall/scrubbing or a protected proxy for volumetric attacks.
- **PacketEvents mode is application-layer and post-decode.** Connections are admitted on the first handshake packet, and packets have already passed through Netty/Minecraft decoding; rejected clients received a minimal pipeline. Native Paper 1.21.1 rejects earlier, before any decoder/player object and before packet decoding.
- **Payload checks on future versions are best-effort** until PacketEvents supports those protocol changes; a wrapper failure passes the packet through with a warning while rate and size limits remain active.
- **A distributed low-and-slow attack below thresholds** looks like legitimate traffic to counters. Tune limits and keep upstream protection.
- **Not an anti-cheat** and not a replacement for item/NBT exploit audits or server permission reviews.
- **Folia is not supported.** The automated matrix covers Minecraft 1.21.x and 26.1.2. Paper 26.4 (Java 25) passed a startup/enable smoke test only; 26.2–26.4 are outside the live test matrix.

## Links

- [Source code, full docs and configuration reference](https://github.com/YaroslavPetrushenko/AegisPacketShield)
- [Issue tracker](https://github.com/YaroslavPetrushenko/AegisPacketShield/issues)
- [Latest release](https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/latest)
- [License](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/LICENSE) — source-available, all rights reserved. Code is public for viewing only; reuse requires prior written permission. Releases published before this change remain under MIT for those releases.

Built for server owners who are tired of choosing between lag, crashes and guesswork.
