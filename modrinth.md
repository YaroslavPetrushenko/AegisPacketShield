# AegisPacketShield

**Application-layer anti-DDoS and packet-exploit protection for Minecraft 1.21.x and 26.1.x on Paper, Purpur, Folia, Spigot and Bukkit-based servers.**

![AegisPacketShield banner](https://raw.githubusercontent.com/YaroslavPetrushenko/AegisPacketShield/main/assets/banner.png)

AegisPacketShield blocks connection floods, packet spam and malformed payloads before they can hurt your server. Both runtimes enforce pre-zlib frame caps. On **Paper and Folia** it runs a fast, zero-dependency native Netty runtime. On **Spigot, Purpur and Bukkit-based servers** it uses a version-independent **PacketEvents** runtime. Install PacketEvents 2.15.1+ alongside it for those cores; Paper/Folia can also force compatibility mode or fall back to it when PacketEvents is installed.

It is an independent, modern alternative to classic packet guards such as LPX AntiPacketExploit — not a fork or copy.

## Two runtimes, one jar

| | Native runtime | PacketEvents runtime |
|---|---|---|
| Server | Paper/Folia 1.21.x and 26.x (native tested on 1.21.1, 1.21.4, 1.21.8, 1.21.11, 26.1.2) | Spigot, Purpur and Bukkit-based cores on 1.21.x/26.1.2; fallback for Paper/Folia |
| Extra dependency | None | [PacketEvents](https://modrinth.com/plugin/packetevents) 2.15.1+ |
| Connection admission | Before Minecraft creates a decoder/player object | On the first inbound handshake packet |
| Packet size/rate guard | Pre-zlib compressed/declared-size caps, then before packet decoding | Pre-zlib compressed/declared-size caps, then on inbound packets via PacketEvents |
| 34 packet-family limits + payload checks | Paper/Folia internals | Version-independent PacketEvents wrappers |
| IP blocklist, whitelist, auto-block, adaptive anti-bot, attack mode, panic | Yes | Yes |

Set `runtime-mode` in `config.yml`: `auto` (default), `native` or `packetevents`. `auto` picks native on Paper/Folia 1.21.x/26.x and PacketEvents on other cores. If native setup fails and PacketEvents is installed, it falls back automatically; otherwise the plugin disables itself with a clear error.

## Features

- **Connection guard:** per-IP and global handshake buckets, per-IP/global concurrent limits, IPv6 `/64` grouping, persistent blocklist/whitelist, automatic temporary IP blocks, overload-triggered attack mode and manual panic.
- **Adaptive anti-bot:** global-bucket pressure tightens per-IP handshake and per-session frame/byte/packet budgets in 5% steps down to a configurable floor, then recovers after calm. Repeat auto-blocks for the same IP escalate by a configured multiplier up to `max-block-seconds`; a manual unban forgets the strike history.
- **Packet/frame guard:** both runtimes reject oversized compressed/declared frames before zlib, then enforce max decompressed size, per-session frame and byte rate, server-wide budget, and an immediate overload signal. Native Paper/Folia runs the frame guard before packet decoding; the compatibility runtime runs it through PacketEvents.
- **Packet guard:** 34 configurable packet-family limits plus payload validation for chat, commands, tab-complete, custom payloads, client brand, container clicks, books, signs, command blocks and more.
- **Operations:** `/aps status`, `/aps gui`, `/aps reload`, `/aps alerts`, `/aps banip`, `/aps unbanip`, `/aps listips`, `/aps debug`, `/aps panic`; a read-only history/blocklist GUI, rate-limited staff alerts and a content-free debug log.
- **Developer API:** a public `AegisPacketShieldApi` service for live metrics, recent violations, blocklist access and block/unblock control, safe from async and Folia threads.
- **Fail-closed startup:** invalid config, failed native hook, or missing PacketEvents on a compatibility server disables the plugin with an explanatory log message.

## Compatibility matrix

| Core | 1.21.1 | 1.21.4 | 1.21.8 | 1.21.11 | 26.1.2 | Runtime |
|---|---|---|---|---|---|---|
| Paper | tested | tested | tested | tested | tested | Native Netty on all listed versions; no PacketEvents needed |
| Spigot | tested | via PacketEvents | via PacketEvents | tested | tested | PacketEvents |
| Folia | not tested | not tested | not tested | tested | tested | Native Netty on tested versions; PacketEvents fallback |
| Purpur | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | PacketEvents |
| Bukkit-based forks | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | PacketEvents |

**Automated smoke coverage:** historical 2.0.0 runs covered Paper 1.21.1 native (11/11), Paper 1.21.1 with PacketEvents (12/12), Paper 1.21.4/1.21.8/1.21.11 (12/12 each), Paper 26.1.2 with Java 25 (12/12), Spigot 1.21.1/1.21.11 (12/12 each) and Spigot 26.1.2 with Java 25 (12/12). Version 2.1.0 revalidated native Paper 1.21.1 (12/12), Spigot 1.21.11 (13/13), Folia 1.21.11 (13/13) and Folia 26.1.2 with Java 25 (13/13). Version 2.2.0 passed an 11/11 decompression-bomb suite on each of Folia 1.21.11, Folia 26.1.2 and Spigot 1.21.11 (10/10 on native Paper 1.21.1 in 2.1.0). Version 2.3.0 auto-selects native Netty on Paper/Folia without PacketEvents: 12/12 native smoke on Paper 1.21.1, 1.21.4, 1.21.8, 1.21.11 and 26.1.2 and Folia 1.21.11/26.1.2; 12/12 native packet probes on Folia 1.21.11 and 26.1.2; 11/11 on Folia 1.21.11 with PacketEvents installed (native selected); 11/11 on Spigot 1.21.11 auto-selecting compatibility. 26.2–26.4 remain outside the live test matrix; Paper 26.4 with Java 25 passed a startup/enable smoke test only.

## Installation

### Paper/Folia 1.21.x and 26.x (zero dependencies)

1. Install Java 21 (or Java 25 for 26.1.2) and Paper/Folia 1.21.x/26.x.
2. Put `AegisPacketShield-2.5.0.jar` into `plugins/`.
3. Restart. Check the console for `enabled in native-netty mode`.

### Spigot/Purpur/Bukkit-based 1.21.x and 26.1.2 with PacketEvents

1. Install Java 21 (1.21.x) or Java 25 (26.1.2) and your server core.
2. Put [PacketEvents 2.15.1+](https://modrinth.com/plugin/packetevents) into `plugins/`.
3. Put `AegisPacketShield-2.5.0.jar` into `plugins/` and restart.
4. Confirm the console reports `enabled in packetevents-compat mode`.

If PacketEvents is absent on a server that needs it, AegisPacketShield disables itself and prints the exact requirement.

Spigot 1.21.11 was validated with Java 21 and PacketEvents 2.15.1. Paper/Folia can force this runtime with `runtime-mode: packetevents`, or fall back to it if native startup fails. PacketEvents must support your exact server build.

## Commands

Main command `/aegisps` — aliases `/aps`, `/ag`.

| Command | Purpose | Permission |
|---|---|---|
| `/aps status` | TPS, sessions, protection state and counters | `aegisps.command.status` |
| `/aps gui` | Open the recent-violations and blocked-IPs GUI | `aegisps.command.status` |
| `/aps reload` | Reload config and messages | `aegisps.command.reload` |
| `/aps alerts` | Toggle alerts for yourself | `aegisps.alerts` |
| `/aps banip <ip> [duration\|perm] [reason]` | Block an IP and kick matching sessions | `aegisps.command.banip` |
| `/aps unbanip <ip>` / `/aps listips [page]` | Manage/inspect the IP blocklist | `aegisps.command.banip` |
| `/aps debug <player> [seconds]` | Content-free packet log for one player | `aegisps.command.debug` |
| `/aps panic [on\|off] [seconds]` | Reject new non-whitelisted connections; `off` also clears attack mode | `aegisps.command.panic` |

`aegisps.admin` grants all of the above by default (OP). `aegisps.bypass` (or `packet-guard.bypass-players`) exempts a trusted player from packet guard only; connection and frame limits still apply.

## Developer API

Add-ons can load the registered service with `Bukkit.getServicesManager().load(AegisPacketShieldApi.class)`:

```java
AegisPacketShieldApi api = Bukkit.getServicesManager().load(AegisPacketShieldApi.class);
AegisMetrics metrics = api.metrics();
AntiBotStatus antiBot = api.antiBotStatus();
List<ViolationRecord> recent = api.recentViolations(20);
api.blockIp("203.0.113.7", Duration.ofMinutes(10), "Under attack");
api.openHistoryGui(player);
```

All methods are thread-safe for async/Folia use. `antiBotStatus()` reports the current adaptive rate scale, tightenings and escalated blocks. The violation history keeps the latest 256 content-free packet/frame/compression violations in memory. `blockIp` does not kick sessions already online; use `/aps banip` for that. Full reference: [docs/API.md](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/docs/API.md).

## Defaults that work out of the box

- global concurrent connections `2000`; per-IP `6`;
- per-IP handshakes `2/s`, burst `4`; global `250/s`, burst `500`;
- attack mode after `25` global handshake rejections or `500` frame drops in `10s`, lasting `30s`;
- max decompressed frame `512 KiB`, max compressed payload `512 KiB` checked before zlib; frames `100/s`, burst `200`; bytes `512 KiB/s`, burst `2 MiB`;
- total packets `150/s`, burst `300`;
- IP auto-block after `8` violations in `60s`, lasting `300s` (`block-on-packet-violation` is off by default);
- adaptive anti-bot tightens per-IP/per-session budgets in 5% steps down to `25%` under global pressure and recovers over `30s`; repeat auto-blocks grow by `2x` per offense, from the `300s` base up to `24h`, with strike history forgotten after `24h` or a manual unban;
- IP blocklist/whitelist and messages are stored in `plugins/AegisPacketShield/`.

Full comments and tuning guidance are in the [README](https://github.com/YaroslavPetrushenko/AegisPacketShield#configuration) and [config.yml](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/src/main/resources/config.yml).

### Heavy mods, Geyser or schematic printers

Aggressive limits can annoy modded clients, Bedrock/Geyser players or builders. Test on staging, raise the relevant `rate-limits`/`payload-limits`, and grant `aegisps.bypass` or add names to `bypass-players` (packet guard only). Use `connection-guard.whitelist` only for addresses you control.

### Behind Velocity or BungeeCord

Set `connection-guard.behind-proxy: true`. The plugin sees the proxy's address, so IP-based admission, IP bans and panic are skipped; packet/frame guards keep working, and adaptive per-session frame/byte/packet tightening still follows global frame pressure. Keep volumetric DDoS protection and connection limits on the proxy/host.

## Red-team tested

The native runtime was attacked as an external client on Paper 1.21.1 build 133:

- **28/28 network checks** — single-IP burst auto-block, slowloris, malformed/state-confused connections, a 700-source distributed handshake flood (attack mode activated, TPS stayed 20.00, working set grew about 3 MB), automatic recovery and IP-ban persistence across restart.
- **23/23 in-game protocol checks** — exact boundary tests for rename, brand, custom payload, books, command blocks, commands, tab-complete and container clicks; seven rate-limit families; 12-bot legitimate-rate mixed load with no false kicks.
- Red-team testing found and fixed two real bugs (nested movement-packet classification and the client-brand length limit). Both fixes are in 2.0.0 with regression tests.

Version 2.0.0 adds the PacketEvents compatibility runtime and passed live smoke tests across Paper 1.21.1 (native and PacketEvents), Paper 1.21.4, 1.21.8, 1.21.11 and 26.1.2, plus Spigot 1.21.1, 1.21.11 and 26.1.2. Dedicated PacketEvents payload suites passed 10/10 on Paper 1.21.11, Paper 26.1.2, Spigot 1.21.11 and Spigot 26.1.2.

Version 2.1.0 added Folia support and native pre-zlib validation; version 2.2.0 extended pre-zlib validation to the PacketEvents compatibility runtime (Paper/Folia compression events; PacketEvents `SET_COMPRESSION` on Spigot/Bukkit). Version 2.3.0 makes native Netty the auto-selected backend on Paper/Folia without PacketEvents. Live validation on 2.3.0: 32 unit tests; 12/12 native smoke on Paper 1.21.1, 1.21.4, 1.21.8, 1.21.11, 26.1.2 and Folia 1.21.11/26.1.2; 12/12 native packet probes on Folia 1.21.11 and 26.1.2; 11/11 on Folia 1.21.11 with PacketEvents installed (native selected); 11/11 on Spigot 1.21.11 auto-selecting compatibility. A newly supported byte[] brand payload path keeps the client-brand limit active on 1.21.11 and 26.1.2.

Version 2.4.0 adds the public `AegisPacketShieldApi` service, the bounded recent-violation history and the `/aps gui` operator menu. Live validation on the 2.4.0 build: 34 unit tests; the observability suite passed 11/11 on both Paper 1.21.11 and Folia 1.21.11 (service lookup, live metrics, violation history, block/isBlocked/blockedIps/unblock, GUI open and click re-render, clean stop and no plugin exceptions).

Version 2.5.0 adds adaptive anti-bot rate scaling and escalating auto-blocks. Live validation on the final 2.5.0 build: **49 unit tests** and **75/75** anti-bot checks across six runs — Paper 1.21.11 and Folia 1.21.11 native, plus Paper 1.21.11 forced onto the PacketEvents 2.15.1 runtime. Every runtime passed 11/11 adaptive checks (tightening, recovery, alert/status/API visibility) and 14/14 escalation checks (2s→6s→10s blocks, capped escalation counter, manual unban reset, clean stop and no plugin exceptions).

Read the [full validation and setup guide](https://github.com/YaroslavPetrushenko/AegisPacketShield#security-validation).

## Honest scope: what this plugin does not do

- **It is not an L3/L4 DDoS mitigation appliance.** It cannot stop UDP floods, SYN floods or link saturation. Use host firewall/scrubbing or a protected proxy for volumetric attacks.
- **PacketEvents mode is application-layer and post-decode.** Connections are admitted on the first handshake packet, and packets have already passed through Netty/Minecraft decoding; rejected clients received a minimal pipeline. Both runtimes check compressed/declared sizes before zlib; native Paper/Folia additionally rejects connections before a decoder exists and runs its frame guard before packet decoding. On compatibility runtimes pre-zlib detection depends on the Paper compression event or PacketEvents' outbound `SET_COMPRESSION` event; if a custom fork changes either path, the post-decompression guard remains active.
- **Payload checks on future versions are best-effort** until PacketEvents supports those protocol changes; a wrapper failure passes the packet through with a warning while rate and size limits remain active.
- **Adaptive anti-bot is pressure-based, not a CAPTCHA or behavioural bot detector.** A burst of legitimate reconnects can temporarily tighten limits for everyone, while a distributed low-and-slow botnet below global thresholds can still look like normal traffic. Tune `anti-bot` thresholds on staging; escalation memory is in-memory and resets on restart or manual unban.
- **A distributed low-and-slow attack below thresholds** looks like legitimate traffic to counters. Tune limits and keep upstream protection.
- **Not an anti-cheat** and not a replacement for item/NBT exploit audits or server permission reviews.
- **Native runtime is validated on Paper 1.21.1/1.21.4/1.21.8/1.21.11/26.1.2 and Folia 1.21.11/26.1.2.** Other Paper/Folia versions attempt native in `auto` mode and fall back to PacketEvents if installed; Spigot, Purpur and Bukkit-based cores use PacketEvents. Paper 26.4 (Java 25) passed a startup/enable smoke test only; 26.2–26.4 are outside the live test matrix.

## Links

- [Source code, full docs and configuration reference](https://github.com/YaroslavPetrushenko/AegisPacketShield)
- [Issue tracker](https://github.com/YaroslavPetrushenko/AegisPacketShield/issues)
- [Latest release](https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/latest)
- [License](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/LICENSE) — source-available, all rights reserved. Code is public for viewing only; reuse requires prior written permission. Releases published before this change remain under MIT for those releases.

Built for server owners who are tired of choosing between lag, crashes and guesswork.
