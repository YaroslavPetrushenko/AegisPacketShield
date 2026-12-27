# AegisPacketShield

[![Build](https://github.com/YaroslavPetrushenko/AegisPacketShield/actions/workflows/build.yml/badge.svg)](https://github.com/YaroslavPetrushenko/AegisPacketShield/actions/workflows/build.yml)
[![Modrinth](https://img.shields.io/modrinth/v/aegis-packet-shield?label=modrinth&logo=modrinth)](https://modrinth.com/plugin/aegis-packet-shield)
[![Downloads](https://img.shields.io/modrinth/dt/aegis-packet-shield?label=downloads&logo=modrinth)](https://modrinth.com/plugin/aegis-packet-shield)
[![License](https://img.shields.io/github/license/YaroslavPetrushenko/AegisPacketShield)](LICENSE)
[![Paper 1.21.1](https://img.shields.io/badge/Paper-1.21.1-2b8cff)](https://papermc.io/)
[![Java 21](https://img.shields.io/badge/Java-21-orange)](https://adoptium.net/)

![AegisPacketShield banner](assets/banner.png)

**Application-layer anti-DDoS and packet-exploit protection for Paper 1.21.1.**

AegisPacketShield is a fail-closed, zero-dependency server shield that rejects abusive
connections before Minecraft allocates a decoder, rate-limits decompressed frames before
packet decoding, and inspects decoded packets before the vanilla handler sees them. It is an independent,
modern alternative to classic packet guards such as LPX - not a fork or copy of LPX.

[**Download on Modrinth**](https://modrinth.com/plugin/aegis-packet-shield) ·
[Report a bug](https://github.com/YaroslavPetrushenko/AegisPacketShield/issues) ·
[Source code](https://github.com/YaroslavPetrushenko/AegisPacketShield)

## Why AegisPacketShield?

- **Stops junk earlier.** Connection admission happens before the Minecraft pipeline exists.
  Oversized frames and frame floods are rejected before the packet decoder.
- **Protects the handlers you already run.** 34 per-packet-type rate limits and payload
  checks catch chat floods, book abuse, oversized custom payloads, tab-complete spam,
  command-block abuse and more.
- **Survives a real botnet.** Per-IP and global token buckets, IPv6 `/64` grouping,
  automatic IP blocks, an overload-triggered attack mode and a manual panic switch.
- **Fails closed.** Invalid configuration or a failed Netty hook disables the plugin with a
  clear log message instead of running silently unprotected.
- **No runtime dependencies.** Only Paper 1.21.1 and Java 21 are required.

## At a glance

| | |
|---|---|
| Server | Paper 1.21.1 (tested on build 133; Java 21) |
| Loader | Paper; `api-version: 1.21` |
| Runtime dependencies | None |
| Command | `/aegisps` (aliases `/aps`, `/ag`) |
| Permissions | `aegisps.admin` and granular `aegisps.*` nodes |
| Storage | `config.yml`, `messages.yml`, `blocked-ips.yml`, `alerts.yml`, optional debug logs |
| License | MIT |
| Folia | Not supported |

## How it works

```text
TCP accept
  └─ ServerBootstrapAcceptor (Netty)
       └─ GuardChannelInitializer
            ├─ ConnectionGuard.openSession()
            │    ├─ IP blocklist
            │    ├─ whitelist
            │    ├─ panic / attack mode
            │    ├─ max connections, per-IP cap, per-IP handshake bucket
            │    ├─ global handshake bucket
            │    └─ reject → close before any vanilla pipeline is built
            └─ Paper's ChannelInitializer
                 ├─ splitter
                 ├─ decompression         ← Paper's CompressionDecoder (inserted at login)
                 ├─ FrameGuardHandler    ← frame size, frame rate, byte rate
                 ├─ decoder              ← packet id + payload codec
                 ├─ PacketGuardHandler   ← 34 rate limits + payload validation
                 └─ packet_handler       ← vanilla Minecraft handlers
```

The shield has three layers:

### 1. Connection guard - before Minecraft

- Per-IP concurrent connection cap and handshake token bucket.
- Global concurrent TCP cap and global handshake budget for distributed bot joins.
- IPv6 addresses are grouped by prefix (`/64` by default), so rotating inside one subnet
  does not bypass limits.
- Persistent IP blocklist with temporary and permanent entries.
- Optional automatic temporary IP blocks after repeated connection-limit violations.
- Overload-triggered **attack mode** that rejects new non-whitelisted connections.
- Manual **panic mode** for an operator-controlled emergency stop.
- Whitelisted IPs bypass connection limits and attack/panic mode; the blacklist still wins.

### 2. Frame guard - before the packet decoder

- Maximum frame size (512 KiB by default; vanilla allows up to 2 MiB).
- Per-session frame rate and receive-byte rate.
- Server-wide frame budget: excess frames are dropped rather than resetting every player,
  while persistent senders are removed by per-session limits.

At channel initialization the guard is added right after Paper's frame splitter. Once
compression is negotiated, Paper inserts its decompressor directly after the splitter, so
the guard runs after decompression and before packet-id decoding. This means frame limits
are enforced on decompressed frames before the packet decoder and NBT parsing; the
compressed frame itself is bounded by Paper's native limits.

### 3. Packet guard - before the vanilla handler

- Global packet budget plus 34 configurable packet-family limits:
  chat, commands, tab-complete, custom payloads, container clicks/buttons, recipes,
  books, creative slots, item use, player actions/commands/input, interactions, movement,
  vehicles, swings, keep-alive, pong, held item, item rename, signs, command blocks,
  structure blocks, beacons, jigsaw, client commands, chat acknowledgements/sessions,
  resource packs, cookies, client information and custom query answers.
- Payload checks for message/command lengths, sign lines, book pages/length/total/title,
  changed container slots, custom payload size and client brand length.
- Blocked custom payload channels by exact identifier.
- Bypass via `aegisps.bypass` or `bypass-players` (packet guard only).
- Violations produce a clear kick screen and a rate-limited staff alert.

## See it in action

![Protection status card](assets/status-demo.png)

![Architecture diagram](assets/architecture.png)

## Installation

1. Download [`AegisPacketShield-1.0.1.jar`](https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/latest)
   or build it from source.
2. Put the jar into your server's `plugins/` directory.
3. Restart the server (do not use `/reload`).
4. First start creates:
   - `plugins/AegisPacketShield/config.yml`
   - `plugins/AegisPacketShield/messages.yml`
   - `plugins/AegisPacketShield/blocked-ips.yml` after the first IP block
   - `plugins/AegisPacketShield/alerts.yml` after the first `/aps alerts` toggle
   - `plugins/AegisPacketShield/logs/packet-debug-YYYY-MM-DD.log` after `/aps debug`
5. Verify the hook in the console:

```text
[AegisPacketShield] AegisPacketShield: Netty hook installed on 1 listener(s).
[AegisPacketShield] AegisPacketShield 1.0.1 enabled. connection-guard=true, frame-guard=true, packet-guard=true
```

If the hook or configuration cannot be installed, the plugin disables itself and logs the
reason. It never silently runs without protection.

## Commands

Main command: `/aegisps` — aliases `/aps`, `/ag`.

| Command | What it does | Permission |
|---|---|---|
| `/aps help` | Show available subcommands | — |
| `/aps status` | TPS, online players, active sessions, protection state, counters | `aegisps.command.status` |
| `/aps reload` | Reload `config.yml` and `messages.yml`; old settings stay on error | `aegisps.command.reload` |
| `/aps alerts` | Toggle security alerts for yourself (persisted) | `aegisps.alerts` |
| `/aps banip <ip> [duration\|perm] [reason]` | Block an IP and disconnect active sessions from it | `aegisps.command.banip` |
| `/aps unbanip <ip>` | Remove an IP from the blocklist | `aegisps.command.banip` |
| `/aps listips [page]` | List blocked IPs (8 per page) | `aegisps.command.banip` |
| `/aps debug <player> [seconds]` | Log one player's packet classes and sizes; `0` disables | `aegisps.command.debug` |
| `/aps panic [on\|off] [seconds]` | Reject all new non-whitelisted connections; `off` also clears attack mode | `aegisps.command.panic` |

Examples:

```text
/aps banip 203.0.113.7 2h connection flood
/aps banip 2001:db8:1:2::10 perm
/aps banip 198.51.100.20 griefing
/aps unbanip 203.0.113.7
/aps debug Steve 90
/aps panic on 60
```

Durations: `30s`, `10m`, `2h`, `7d`, `2w`, combinations such as `1h30m`, or `perm` /
`permanent` / `forever`. If no duration is given, the block is permanent. If the second
argument is not a duration, it is treated as the start of the reason.

For IPv6, the key is the prefix configured by `connection-guard.ipv6-prefix-length`
(`/64` by default). For example, banning `2001:db8:1:2::10` blocks the whole
`2001:db8:1:2:0:0:0:0/64` group, which is also what `/aps listips` shows.

## Permissions

| Permission | Purpose | Default |
|---|---|---|
| `aegisps.admin` | Parent of all command and alert permissions | OP |
| `aegisps.command.status` | `/aps status` | false |
| `aegisps.command.reload` | `/aps reload` | false |
| `aegisps.command.banip` | `/aps banip`, `unbanip`, `listips` | false |
| `aegisps.command.debug` | `/aps debug` | false |
| `aegisps.command.panic` | `/aps panic` | false |
| `aegisps.alerts` | Receive and toggle security alerts | OP |
| `aegisps.bypass` | Bypass packet guard (not connection/frame limits) | false |

The top-level command has no permission node: each subcommand checks its own permission.
You can grant only `aegisps.alerts` or only `aegisps.command.status` if that is all a staff
member needs.

## Configuration

[`config.yml`](src/main/resources/config.yml) is fully commented in English. Every value is
validated at load time: a missing key, wrong type or out-of-range value rejects the file
with the exact YAML path. After `/aps reload`, new limits also apply to existing sessions
(their token buckets are rebuilt lazily).

Key settings:

| Setting | Default | Purpose |
|---|---:|---|
| `connection-guard.enabled` | `true` | Enable pre-Minecraft TCP admission |
| `connection-guard.behind-proxy` | `false` | Server is behind Velocity/BungeeCord; disable IP limits and IP bans |
| `connection-guard.whitelist` | `[]` | IPs / IPv6 prefixes / `*` that bypass limits and attack mode |
| `connection-guard.ipv6-prefix-length` | `64` | IPv6 grouping for limits and bans |
| `connection-guard.max-connections-per-ip` | `6` | Concurrent connections per IP; `0` disables |
| `connection-guard.handshake-rate-per-ip` / `handshake-burst-per-ip` | `2.0` / `4` | Per-IP new-connection rate and burst |
| `connection-guard.max-connections` | `2000` | Global concurrent TCP cap; `0` disables |
| `connection-guard.global-handshake-rate` / `global-handshake-burst` | `250.0` / `500` | Global new-connection rate and burst |
| `connection-guard.max-tracked-ips` | `50000` | Memory bound for IP records |
| `connection-guard.auto-block.*` | see file | Auto-block after 8 violations in 60s for 300s; optional IP block on packet violations |
| `attack-mode.activation-threshold` | `25` | Global handshake rejections in the window that trigger attack mode |
| `attack-mode.frame-drop-threshold` | `500` | Global frame drops in the window that trigger attack mode |
| `attack-mode.window-seconds` / `duration-seconds` | `10` / `30` | Detection window and attack-mode duration |
| `attack-mode.reject-new-connections` | `true` | Reject new connections during attack mode (whitelist still passes) |
| `frame-guard.max-frame-bytes` | `524288` | Maximum frame before the decoder (hard cap 2 MiB) |
| `frame-guard.frames-per-second` / `frame-burst` | `100.0` / `200` | Per-session frame limit |
| `frame-guard.bytes-per-second` / `byte-burst` | `524288.0` / `2097152` | Per-session receive rate |
| `frame-guard.global-frames-per-second` / `global-frame-burst` | `100000.0` / `200000` | Server-wide frame budget |
| `packet-guard.enabled` | `true` | Enable decoded-packet checks |
| `packet-guard.bypass-permission` | `aegisps.bypass` | Permission for packet-guard bypass |
| `packet-guard.bypass-players` | `[]` | Names that bypass packet guard without the permission |
| `packet-guard.total.rate` / `burst` | `150.0` / `300` | Total packet budget per player |
| `packet-guard.rate-limits.*` | see file | Per-family packet rates and bursts |
| `packet-guard.payload-limits.*` | see file | Maximum field sizes and blocked custom channels |
| `alerts.cooldown-seconds` | `5.0` | Minimum interval between same-category alerts; suppressed alerts are folded into a counter |

`rate` is packets per second; `burst` is the number of tokens that may be spent immediately.
For example, `rate: 3.0, burst: 5` allows five packets at once and then sustains three
packets per second. `burst` must be at least `1`.

### Running behind a proxy

If Velocity or BungeeCord sits in front of Paper, the plugin sees the proxy's TCP address,
not the player's. Set:

```yaml
connection-guard:
  behind-proxy: true
```

Then:

- `connection-guard` (IP limits, global admission, IP bans, panic) is skipped so the whole
  proxy is not blocked as one IP;
- `frame-guard` and `packet-guard` keep working;
- the global frame budget and attack-mode alerts may still trigger, but new proxy
  connections are not rejected by this plugin;
- `/aps banip` and `/aps panic on` are not an effective anti-DDoS control through a proxy -
  use firewall, scrubbing and rate limits on the proxy itself.

Even when the proxy forwards real client IPs via PROXY protocol, Paper decodes that header
after AegisPacketShield has admitted the TCP connection, so the outer perimeter still needs
`behind-proxy: true`.

## Security validation

Version 1.0.1 was tested as an external attacker against a live Paper 1.21.1 build 133
server in offline mode. The temporary test server, attack scripts and test worlds are not
part of this repository and were removed after testing.

**Network layer — 28/28 checks passed**

- Single IP: 16 rapid connection attempts, only 4 survived the handshake; the source was
  automatically blocked after repeated violations and appeared in `/aps listips`.
- `/aps unbanip` restored access; a manual ban survived a full server restart and remained
  enforced after restart.
- Slowloris: 24 half-open sessions from distinct loopback IPs held for a while; console
  and normal status pings stayed responsive, and sessions were released on disconnect.
- 10 malformed / state-confused protocol inputs (random bytes, legacy ping, invalid VarInt,
  huge declared frame, invalid next state, wrong protocol state, etc.) caused no crash and
  no plugin exceptions.
- Distributed flood: 700 connections from 700 distinct loopback IPs; 528 were served and 185
  rejected, attack mode activated automatically. Console status answered in 76 ms with TPS
  20.00 and roughly 3 MB working-set growth. Attack mode expired after 30 s and new joins
  recovered automatically.
- 12 ordinary joins from distinct IPs succeeded after the attack; no plugin stack traces.

**Game layer over the real 1.21.1 protocol — 23/23 checks passed**

- Boundary values: the packet at the limit passes, limit + 1 is kicked with the expected
  check:
  - item rename 64 / 65 characters;
  - client brand 128 / 129 characters;
  - unknown custom payload 8192 / 8193 bytes;
  - book 30 / 31 pages and 18000 / 18018 characters;
  - command-block command 2048 / 2049 characters;
  - chat command 1024 / 1025 characters;
  - tab-complete text 512 / 513 characters;
  - container changed slots 64 / 65;
  - blocked custom payload channel.
- Rate limits fired for `chat`, `command-suggestions`, `custom-payload`, `swing`, `command`,
  `movement` and `container-click`.
- 12 bots generated mixed legitimate-rate traffic (movement, swings, tab-complete, custom
  payload, chat): 3288 packets processed, all 12 stayed online, TPS 20.00, no false kicks.
- A normal player could still join and chat after all attack scenarios; no plugin errors.

**Fixed in 1.0.1 thanks to red-team testing**

1. Nested packet subclasses (for example `ServerboundMovePlayerPacket$StatusOnly`) were
   not classified, so the `movement` rate limit did not apply. Packet names are now derived
   from binary names and normalized to the outer packet type; regression tests cover all
   four movement subclasses.
2. Paper 1.21.1 decodes every serverbound `custom_payload` as `DiscardedPayload`, so the
   `BrandPayload` branch was unreachable and `custom-payload-brand-chars` had no effect.
   Brand length is now decoded from the payload buffer as a Minecraft string (VarInt byte
   length + UTF-8) without moving buffer indices; unit tests cover ASCII, multibyte UTF-8
   and malformed buffers.

### Honest limitations

- This is **L7 / Minecraft-application protection**. It cannot stop volumetric L3/L4 attacks
  (UDP floods, SYN floods, link saturation). Use hosting firewall/scrubbing or a protected
  proxy for that.
- TCP connections still complete before the plugin can reject them at the application
  layer. The win is that rejected clients never get a Minecraft decoder or player object.
- A distributed low-and-slow attack that stays below configured thresholds is
  indistinguishable from legitimate traffic by packet counters alone. Tune
  `global-handshake-*` and `attack-mode.*` for your server, and keep upstream DDoS
  protection on the proxy/host.
- Slowloris sessions within per-IP budgets occupy slots until Paper's read timeout;
  `max-connections` and `max-connections-per-ip` bound the scale but do not eliminate the
  timeout. Lower Paper's `timeout` if this is a concern.
- Network decompression happens in Paper's `CompressionDecoder` immediately after the
  frame splitter, before the frame guard. Paper's compressed/uncompressed bounds still
  apply, and the frame guard caps the decompressed frame before packet-id decoding and NBT
  parsing, but this is not a pre-decompression compression-bomb filter.
- Aggressive limits can affect heavy modded clients, schematic printers, Geyser/Bedrock
  clients and large books/commands. Tune `rate-limits` / `payload-limits` on a test server
  and use `aegisps.bypass` or `bypass-players` for trusted builders. Bypass removes only
  packet-guard checks; use `connection-guard.whitelist` for the outer perimeter.
- `connection-guard.whitelist` deliberately bypasses connection limits and attack mode.
  Only add addresses you control. IP auto-blocks and manual bans apply to everyone behind
  the same NAT; `block-on-packet-violation` is off by default for that reason.
- Payload checks use Paper 1.21.1 NMS packet accessors. If a future server build changes
  them, that payload check fails open with a once-per-minute warning, while rate limits and
  frame guard continue to work. Only Paper 1.21.1 is supported and tested.
- Vanilla Paper already throttles book editing (once per second) and long tab-complete
  requests from non-OP players; those checks may trigger before the plugin's own limit.
- Special characters / MiniMessage tags in usernames were rejected by Paper itself before
  the player entered the game. Do not rely on this alone if you use custom proxy plugins
  that inject unvalidated display names into messages.
- A plugin is not an anti-cheat, does not inspect NBT/item contents for illegal creative
  items, and does not replace a full server-hardening review.

## Privacy and logs

- `/aps debug` writes only time, username, IP key, packet class and content-free metrics
  (lengths, page/slot counts, channel name) to
  `plugins/AegisPacketShield/logs/packet-debug-YYYY-MM-DD.log`. Chat, command and book text
  is never recorded.
- Each `/aps debug` activation has a packet limit (`debug-log-max-packets`, 5000 by
  default). A bounded queue of 4096 events drops entries instead of stalling Netty threads.
- IP addresses and block reasons live in `blocked-ips.yml`; they are visible to staff with
  `aegisps.alerts` / command permissions.
- Debug logging is opt-in and expires automatically. Delete old files under `logs/` if you
  do not need them.

## Building from source

Requirements: JDK 21 and Maven 3.9+.

```powershell
git clone https://github.com/YaroslavPetrushenko/AegisPacketShield.git
cd AegisPacketShield
mvn clean test package
```

Output: `target/AegisPacketShield-1.0.1.jar`. Runtime dependencies are not shaded: Paper API
and Netty are `provided` by the server.

The project has **24 unit tests**: token bucket (burst, refill, fractional rates, multiple
permits, concurrent callers), IPv4/IPv6 grouping and literal parsing, duration parsing and
formatting, strict `config.yml` validation, nested packet classification and brand
decoding.

## Project layout

```text
AegisPacketShield/
├─ pom.xml
├─ README.md
├─ CHANGELOG.md
├─ LICENSE
├─ assets/                         # icon, banner and Modrinth gallery images
├─ modrinth.md                     # Modrinth project body
├─ .github/workflows/build.yml     # CI + jar artifact
└─ src/
   ├─ main/
   │  ├─ java/dev/aegisps/
   │  │  ├─ AegisPacketShieldPlugin.java
   │  │  ├─ alert/AlertService.java
   │  │  ├─ command/AegisCommand.java
   │  │  ├─ config/{Settings,MessageService}.java
   │  │  ├─ guard/{ConnectionGuard,ConnectionSession,FrameGuardHandler,
   │  │  │         PacketGuardHandler,PacketInspector,GuardRuntime,
   │  │  │         GuardMetrics,TokenBucket,IpBlockStore}.java
   │  │  ├─ listener/PlayerConnectionListener.java
   │  │  ├─ log/PacketDebugLogger.java
   │  │  ├─ network/{NetworkInjector,GuardChannelInitializer}.java
   │  │  └─ util/{IpUtils,TimeFormat,DurationParser,Reflect}.java
   │  └─ resources/{plugin.yml,config.yml,messages.yml}
   └─ test/java/dev/aegisps/...
```

## Contributing and security reports

- Open an issue for bugs and feature requests:
  <https://github.com/YaroslavPetrushenko/AegisPacketShield/issues>.
- Report security vulnerabilities privately through GitHub's **Report a vulnerability**
  button instead of a public issue.
- Pull requests are welcome. Run `mvn clean verify` and keep user-facing text and comments
  in English.
- When reporting a compatibility issue, include the exact Paper build, Java version, full
  plugin list and the relevant AegisPacketShield log lines.

## License

MIT — see [LICENSE](LICENSE).
