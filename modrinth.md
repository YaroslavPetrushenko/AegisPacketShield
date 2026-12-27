# AegisPacketShield

**Application-layer anti-DDoS and packet-exploit protection for Paper 1.21.1.**

![AegisPacketShield banner](https://raw.githubusercontent.com/YaroslavPetrushenko/AegisPacketShield/main/assets/banner.png)

AegisPacketShield is a free, open-source Paper plugin that protects a Minecraft server from packet exploits, connection floods, bot joins and handler-lag attacks. It rejects abusive connections **before Minecraft allocates a decoder**, limits frames **before packet decoding**, and inspects decoded packets **before the vanilla handler sees them**.

It is an independent, modern alternative to classic packet guards such as LPX AntiPacketExploit — not a fork, not a copy, and with zero runtime dependencies.

## Why servers install it

- **A real outer perimeter.** Per-IP and global token buckets cap new TCP connections before Paper builds a Minecraft pipeline. Rejected clients never get a decoder, player object or vanilla handler.
- **Attack mode that reacts to overload.** When global handshakes or frame budgets are exhausted, AegisPacketShield can automatically reject new non-whitelisted connections for a configurable period — and recover by itself.
- **Permanent and temporary IP blocks.** Repeat offenders are auto-blocked and saved to disk. Operators can `/aps banip`, `/aps unbanip` and `/aps listips`; IPv6 is grouped by `/64` so address rotation inside a subnet does not help an attacker.
- **34 packet-family limits.** Chat, commands, tab-complete, custom payloads, container clicks, recipes, books, creative slots, item use, movement, interactions, swings, command blocks, signs and more each have their own token bucket.
- **Payload guard.** Configurable limits for message and command lengths, book pages/size/title, tab-complete text, item names, command-block commands, changed container slots, custom payload bytes, client brand length and blocked custom channels.
- **Fail-closed startup.** Broken config or an incompatible server pipeline disables the plugin with a clear error instead of leaving the server silently unprotected.
- **Operator-friendly.** `/aps status` shows TPS, active sessions, connection rejections, frame/packet counters, blocked IPs and current attack/panic state; `/aps debug <player>` writes a bounded, content-free packet log; alerts are rate-limited and toggleable per staff member.

## Three layers of defense

1. **Connection guard — before Minecraft.** IP blocklist and whitelist, per-IP connection cap, per-IP and global handshake buckets, IPv6 `/64` grouping, automatic IP blocks, attack mode and panic mode.
2. **Frame guard — before packet decoding.** On decompressed frames (after Paper's splitter/decompressor and before the packet decoder) it enforces one-frame size, per-session frame-rate and byte-rate limits, plus a server-wide frame budget. Oversized frames never reach the packet decoder or NBT parsing.
3. **Packet guard — before the vanilla handler.** A global packet budget, 34 configurable per-family limits, payload-size checks, blocked custom channels, per-player bypass and clean kick screens.

![Protection status shown by /aps status](https://raw.githubusercontent.com/YaroslavPetrushenko/AegisPacketShield/main/assets/status-demo.png)

![AegisPacketShield pipeline architecture](https://raw.githubusercontent.com/YaroslavPetrushenko/AegisPacketShield/main/assets/architecture.png)

## What it protects against

| Threat | Layer | Default behavior |
|---|---|---|
| Bot join flood / connection flood | Connection guard | Per-IP and global token buckets; attack mode on overload |
| Slow or repeated reconnect abuse | Connection guard | Per-IP caps, automatic temporary IP blocks, persistent blocklist |
| Oversized frames / frame flood | Frame guard | Max frame size, frames/s, bytes/s and server-wide frame budget |
| Chat / command spam | Packet guard | 3 packets/s with burst 5 per player |
| Tab-complete spam | Packet guard | 10/s with burst 15 |
| Custom-payload flood or oversized payload | Packet guard | 20/s, 8192 bytes; brand limit 128 characters; optional channel blocklist |
| Book abuse | Packet guard | 30 pages, 1024 chars per page, 18000 total, 32-char title |
| Container-click / recipe / swing / movement spam | Packet guard | Per-family rate limits and payload checks |
| Command-block / sign / item-name abuse | Packet guard | Length limits plus rate limits |

## Commands and permissions

Main command: `/aegisps` — aliases `/aps`, `/ag`.

| Command | Purpose | Permission |
|---|---|---|
| `/aps status` | Protection state and counters | `aegisps.command.status` |
| `/aps reload` | Reload config and messages | `aegisps.command.reload` |
| `/aps alerts` | Toggle alerts for yourself | `aegisps.alerts` |
| `/aps banip <ip> [duration\|perm] [reason]` | Block an IP and kick matching sessions | `aegisps.command.banip` |
| `/aps unbanip <ip>` / `/aps listips [page]` | Manage and inspect the IP blocklist | `aegisps.command.banip` |
| `/aps debug <player> [seconds]` | Content-free packet log for one player | `aegisps.command.debug` |
| `/aps panic [on\|off] [seconds]` | Reject all new non-whitelisted connections; `off` also clears attack mode | `aegisps.command.panic` |

`aegisps.admin` grants all of the above. `aegisps.bypass` (or `packet-guard.bypass-players`) exempts a trusted player from packet guard only; frame and connection limits still apply.

## Installation

1. Install **Paper 1.21.1** with **Java 21**.
2. Put `AegisPacketShield-1.0.1.jar` into `plugins/`.
3. Restart the server.
4. Run `/aps status` as an operator and check the console:

```text
[AegisPacketShield] AegisPacketShield: Netty hook installed on 1 listener(s).
[AegisPacketShield] AegisPacketShield 1.0.1 enabled. connection-guard=true, frame-guard=true, packet-guard=true
```

No other plugins or libraries are required.

## Tuned defaults, fully configurable

The default configuration is designed to be safe for ordinary Paper survival servers while still stopping abusive bursts. Everything is configurable in `config.yml` and validated on load:

- global concurrent connections `2000`; per-IP `6`;
- per-IP handshakes `2/s`, burst `4`; global `250/s`, burst `500`;
- attack mode after `25` global handshake rejections or `500` global frame drops in `10s`, lasting `30s`;
- max frame `512 KiB`; frames `100/s`, burst `200`; bytes `512 KiB/s`, burst `2 MiB`;
- total packets `150/s`, burst `300`;
- IP auto-block after `8` violations in `60s`, lasting `300s` (optional for packet violations, off by default).

See the [full configuration reference](https://github.com/YaroslavPetrushenko/AegisPacketShield#configuration) and [tuning/limitations](https://github.com/YaroslavPetrushenko/AegisPacketShield#honest-limitations).

### Heavy mods, Geyser or schematic printers

Aggressive limits can annoy heavy modded clients, Bedrock/Geyser players or builders. Test on a staging server, raise the relevant `rate-limits`/`payload-limits`, and grant `aegisps.bypass` (packet guard only) or add trusted names to `bypass-players`. For full outer-perimeter exemption use `connection-guard.whitelist` only for addresses you control.

### Running behind Velocity or BungeeCord

Set `connection-guard.behind-proxy: true`. The plugin then sees the proxy's address, so IP-based connection limits, IP bans and panic are skipped; frame guard and packet guard keep working. Put DDoS protection and connection rate limits on the proxy/host. See the [proxy section](https://github.com/YaroslavPetrushenko/AegisPacketShield#running-behind-a-proxy).

## Red-team tested

Version 1.0.1 was attacked as an external client on a live Paper 1.21.1 build 133 server:

- **28/28 network checks passed** — single-IP burst auto-block, slowloris, malformed/state-confused connections, a 700-source distributed handshake flood (attack mode activated, TPS stayed 20.00, memory delta ~3 MB), recovery after attack mode, and IP-ban persistence across restart.
- **23/23 in-game protocol checks passed** — exact boundary checks for rename/brand/custom payload/books/command blocks/commands/tab-complete/container clicks, seven packet-rate limits, blocked channels, 12-bot legitimate-rate mixed load with no false kicks, and no plugin exceptions.
- Red-team testing found and fixed two real bugs: nested movement packets were not classified for the `movement` limit, and the client-brand length limit was ineffective because Paper decodes serverbound custom payloads as `DiscardedPayload`. Both fixes have regression tests.

Read the [full validation report](https://github.com/YaroslavPetrushenko/AegisPacketShield#security-validation).

## Honest scope: what this plugin does not do

- **It is not an L3/L4 DDoS mitigation appliance.** It cannot stop UDP floods, SYN floods or link saturation. Use your host's firewall/scrubbing or a protected proxy for volumetric attacks.
- **TCP connections still complete** before the plugin rejects them at the application layer; the benefit is that rejected clients never receive a Minecraft decoder or player object.
- **A distributed low-and-slow attack below configured thresholds** looks like legitimate traffic to packet counters. Tune thresholds and keep upstream protection.
- **Paper's network decompressor** runs before the frame guard; native compressed/uncompressed limits bound it, and the frame guard caps decompressed frames before packet decoding and NBT parsing.
- **Not an anti-cheat** and not a replacement for auditing item/NBT exploits or server permissions.
- **Paper 1.21.1 only** (tested on build 133). Folia, Spigot and other versions are not supported; Paper forks keeping the same pipeline may work but are untested.

## FAQ

**Is AegisPacketShield a fork of LPX AntiPacketExploit?**  
No. It is an independent implementation for Paper 1.21.1, built from scratch. It covers the same broad job — protecting the server from packet-level abuse — and adds a pre-pipeline connection perimeter, persistent IP blocklist, IPv6 grouping, attack mode/panic controls, an English configuration and red-team-validated boundary checks.

**Will it stop every bot or every crash exploit?**  
No plugin can promise that. AegisPacketShield raises the cost of L7 abuse and blocks the common packet-spam and malformed-payload classes, while remaining fail-closed and honest about upstream L3/L4 limits.

**Does it work with Purpur or other Paper forks?**  
Paper 1.21.1 is the supported and tested target. A fork that keeps Paper's 1.21.1 Netty pipeline may work, but test it first — the plugin refuses to start if the expected pipeline hooks are missing.

**Where do I report bugs?**  
Use [GitHub Issues](https://github.com/YaroslavPetrushenko/AegisPacketShield/issues). Report security problems privately via [GitHub Security Advisories](https://github.com/YaroslavPetrushenko/AegisPacketShield/security/advisories/new).

## Links

- [Source code and documentation](https://github.com/YaroslavPetrushenko/AegisPacketShield)
- [Issue tracker](https://github.com/YaroslavPetrushenko/AegisPacketShield/issues)
- [Latest release](https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/latest)
- [MIT License](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/LICENSE)

Built with care for server owners who are tired of choosing between lag, crashes and guesswork.
