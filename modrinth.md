# AegisPacketShield

**Application-layer anti-DDoS and packet-exploit protection for Minecraft 1.21.x and 26.x on Paper, Purpur, Folia, Spigot, Bukkit-based servers and Arclight NeoForge hybrid servers.**

AegisPacketShield blocks connection floods, packet spam and malformed payloads before they can hurt your server. Both runtimes enforce pre-zlib frame caps. On **Paper and Folia** it runs a fast, zero-dependency native Netty runtime. On **Spigot, Purpur, Bukkit-based servers and Arclight NeoForge hybrid** it uses a version-independent **PacketEvents** runtime. Install PacketEvents 2.15.1+ alongside it for those cores; Paper/Folia can also force compatibility mode or fall back to it when PacketEvents is installed.

Behind **Velocity or BungeeCord**, it can use the server-forwarded real client IP for blocklists, per-IP session limits, packet auto-blocks and eviction instead of treating all players as the proxy address.

It is an independent, modern alternative to classic packet guards such as LPX AntiPacketExploit — not a fork or copy.

## Two runtimes, one jar

| | Native runtime | PacketEvents runtime |
|---|---|---|
| Server | Paper/Folia 1.21.x and 26.x (native tested on 1.21.1, 1.21.4, 1.21.8, 1.21.11, 26.1.2 and Paper 26.2–26.4.1 / Folia 26.2–26.3) | Spigot, Purpur, Bukkit-based cores and Arclight NeoForge hybrid on 1.21.x/26.x; fallback for Paper/Folia |
| Extra dependency | None | [PacketEvents](https://modrinth.com/plugin/packetevents) 2.15.1+ |
| Connection admission | Before Minecraft creates a decoder/player object | On the first inbound handshake packet |
| Packet size/rate guard | Pre-zlib compressed/declared-size caps, then before packet decoding | Pre-zlib compressed/declared-size caps, then on inbound packets via PacketEvents |
| Item/NBT decode guard | Raw item-packet cap/policy before the decoder, then recursive item/component/NBT budgets | Raw cap/policy before Aegis item-wrapper decode, then the same recursive budgets |
| 34 packet-family limits + payload checks | Paper/Folia internals | Version-independent PacketEvents wrappers |
| IP blocklist, whitelist, auto-block, adaptive anti-bot, proxy-aware real client IPs, attack mode, panic | Yes | Yes |

Set `runtime-mode` in `config.yml`: `auto` (default), `native` or `packetevents`. `auto` picks native on Paper/Folia 1.21.x/26.x and PacketEvents on other cores. If native setup fails and PacketEvents is installed, it falls back automatically; otherwise the plugin disables itself with a clear error.

## Features

- **Connection guard:** per-IP and global handshake buckets, per-IP/global concurrent limits, IPv6 `/64` grouping, persistent blocklist/whitelist, automatic temporary IP blocks with a separate cap that never evicts manual blocks, overload-triggered attack mode and manual panic.
- **Adaptive anti-bot:** global-bucket pressure tightens per-IP handshake and per-session frame/byte/packet budgets in 5% steps down to a configurable floor, then recovers after calm. Repeat auto-blocks for the same IP escalate by a configured multiplier up to `max-block-seconds`; strike history persists in `block-strikes.yml` across restarts, is bounded by `max-strike-entries`, and a manual unban forgets it.
- **Proxy-aware client IPs:** behind Velocity modern/legacy forwarding or BungeeCord forwarding, logged-in players use the server-forwarded real IP for the blocklist, per-IP session limit, packet auto-blocks, eviction and logs. Optional `proxy.trusted-proxies` IP/CIDR rules restrict which TCP peers may supply forwarded addresses.
- **Packet/frame guard:** both runtimes reject oversized compressed/declared frames before zlib, then enforce max decompressed size, per-session frame and byte rate, server-wide budget, and an immediate overload signal. Native Paper/Folia runs the frame guard before packet decoding; the compatibility runtime runs it through PacketEvents.
- **Rate Violation Level (VL):** each rate family has an independent episode-gated VL. A lag burst adds at most one weighted award per `episode-seconds`; each family has `enabled`, `action: drop|kick`, `weight`, `min-vl`, `max-vl`, episode/decay and optional `punish-command` overrides under `family-policies`, with global defaults (drop, weight 1, min 1, max `kick-at` 5, decay 30 s). Dropping excess packets is protection; the kick threshold is session hygiene. Payload/command/oversize/pre-zlib violations still kick immediately; `violation-level.enabled: false` restores immediate rate kicks.
- **Packet guard:** 34 configurable packet-family limits plus payload validation for chat, commands, tab-complete, custom payloads, client brand, container clicks, books, signs, command blocks, structure/jigsaw, recipe/cookie fields and more.
- **Item/NBT decode guard (G1):** `packet-guard.item-guard` caps raw container-click/creative-slot packets before decode and recursively bounds decoded items/components/NBT: item depth 4, items per packet 1458, components per item 128, NBT depth 64, NBT elements 1800, list/array entries 256, profile properties 16 and profile bytes 8192. The default `structural` policy rejects over-budget packets without stripping legitimate items; opt-in `creative` and `all` policies deny item packets before decode and document their ghosting trade-offs. Checks appear in `/aps violations` and `/aps status` (`Item guard:`).
- **Command and tab-completion rules:** editable anchored command prefixes and literal tab prefixes/substrings; case-insensitive normalized matching, immediate kick on a match (`command-denied` / `command-suggestion-denied`), packet-guard bypass support, and content-free details that record only the matched rule.
- **Builder/printer mode:** manual `aegisps.builder` permission or automatic activation after a block-placement burst; the per-session `use-item` bucket is multiplied by a configurable `rate-multiplier` (default 4x) for an idle window while total/frame/byte/payload/command limits stay active. Auto activation emits a `builder` alert; `api.builderStatus()` exposes configuration and active sessions.
- **Bedrock profile:** optional Floodgate API detection (loaded by reflection) or an explicit `players` name list gives per-session frame/byte/packet rate scaling (`rate-multiplier`, default 2x, range 1–5); payload, command, hard size, IP/global limits and pre-login admission are unchanged. `/aps status` and `api.bedrockStatus()` expose Floodgate availability and active sessions.
- **Operations:** `/aps status`, `/aps gui`, `/aps reload`, `/aps alerts`, `/aps alerts history`, `/aps banip`, `/aps unbanip`, `/aps listips`, `/aps strikes`, `/aps violations`, `/aps why`, `/aps debug`, `/aps panic`; a read-only history/blocklist GUI, paginated violation history, per-IP diagnostics, rate-limited staff alerts and a content-free debug log.
- **Persisted alert journal and Discord-compatible webhook:** accepted alerts are retained for 14 days / 5000 entries in `alerts-history.log`, listed by `/aps alerts history [page]`, and optionally mirrored to a webhook through a bounded asynchronous queue with limited retries and secret-safe logging.
- **Developer API:** a public `AegisPacketShieldApi` service for live metrics, recent violations, blocklist access and composition summaries, active strike-history summaries and block/unblock control, safe from async and Folia threads.
- **Fail-closed startup:** invalid config, failed native hook, or missing PacketEvents on a compatibility server disables the plugin with an explanatory log message.

## Compatibility matrix

| Core | 1.21.1 | 1.21.4 | 1.21.8 | 1.21.11 | 26.1.2 | Runtime |
|---|---|---|---|---|---|---|
| Paper | tested | tested | tested | tested | tested | Native Netty on all listed versions; no PacketEvents needed |
| Spigot | tested | via PacketEvents | via PacketEvents | tested | tested | PacketEvents |
| Arclight NeoForge hybrid | tested (11/11 smoke, real NeoForge client) | not tested | not tested | not tested | not tested | PacketEvents 2.15.1+; auto mode selects `packetevents-compat` |
| Folia | not tested | not tested | not tested | tested | tested | Native Netty on tested versions; PacketEvents fallback |
| Purpur | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | PacketEvents |
| Bukkit-based forks | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | via PacketEvents | PacketEvents |

**Arclight NeoForge hybrid:** Arclight `NeoForge 1.21.1-1.0.1` (`arclight-1.21.1-1.0.1-8ec9529`, NeoForge 21.1.192) is supported through the PacketEvents compatibility runtime (native Netty injection is Paper/Folia-only). With Aegis 2.31.0, PacketEvents 2.15.1 and Create 6.0.6, **11/11** smoke checks passed: Aegis auto-selected `packetevents-compat`, a real NeoForge client joined, the session bound (`Online: 1 | Active sessions: 1`), play packets were inspected (28 → 31), `Item guard: enabled | Policy: structural` appeared in `/aps status`, shutdown exited 0, and no Aegis/PacketEvents errors were logged (an unrelated PacketEvents update-check HTTP 403 was ignored). The smoke covered startup/lifecycle, real client join, session binding, play-packet inspection and clean shutdown; it did not rerun the full hostile G1 payload matrix on Arclight. Use a compatible NeoForge client; a vanilla-only protocol client did not complete NeoForge configuration in this test.

**Historical coverage:** releases 2.0.0–2.3.0 passed smoke, payload and decompression-bomb suites across Paper 1.21.1/1.21.4/1.21.8/1.21.11, Spigot 1.21.1/1.21.11/26.1.2 and Folia 1.21.11/26.1.2; 2.3.0 made native Netty the default on Paper/Folia. Full historical details are in the README.

### 26.2–26.4.1 validation (2.10.1)

**Native runtime:**

| Core | 26.2 | 26.3 | 26.4 | 26.4.1 |
|---|---|---|---|---|
| Paper | tested | tested | tested | tested |
| Folia | tested | tested | not tested | not tested |

**Compatibility runtime with PacketEvents 2.15.1:**

| Core | 26.2 | 26.3 | 26.4 | 26.4.1 |
|---|---|---|---|---|
| Paper (forced) | not tested | not tested | tested | tested* |
| Purpur (auto) | tested | tested | tested | tested* |
| Spigot (auto) | tested | tested | not tested | tested* |

`tested` means the 17-check payload/rate run described below; `not tested` means no Folia 26.4/26.4.1 build was published, no distinct Spigot 26.4 artifact exists (BuildTools resolves rev 26.4 to the same 26.4.1 jar), or that combination was not run. Java **25.0.5.1**: **15 fresh runs** passed **17/17** checks each (**255/255**) — six native Paper/Folia runs (**102/102**) and nine compatibility runs (**153/153**). Twelve runs (**204 checks**) are in configurations supported by PacketEvents 2.15.1; the three 26.4.1 compatibility runs marked `*` (**51 checks**) passed but are observations because PacketEvents 2.15.1 logs that 26.4.1 is unsupported. Checks: runtime and API state, then real protocol joins with six payload checks (rename-item, book pages, book total length, container-click slots, custom payload, custom brand) and two rate checks (command suggestions, movement); each kick matched API `recentViolations(1)`, with API `payload=6`, `packetRate=2`, no auto-blocks, clean stop and no plugin exceptions. Purpur tested builds: 26.2/2633, 26.3/2662, 26.4/2667, 26.4.1/2669. Spigot tested builds: 26.2/4648, 26.3/4666, 26.4.1/4682. The test-only offline client was `@wp2508/minecraft-protocol` 1.69.10. Other Bukkit-based forks were not individually tested.

**Pre-zlib guard (2.10.1):** four representative 26.x servers passed **12/12** checks each (**48/48**) when raw hostile frames were sent after a real join on a compression-enabled server: Paper 26.4.1 (native), Folia 26.3 (native), Purpur 26.4 (auto PacketEvents) and Spigot 26.3 (auto PacketEvents). A 10,000,000-byte decompression bomb compressed to 9,738 bytes was rejected before zlib as `decompressed-frame-size`; a 600,000-byte compressed body as `compressed-frame-size`; a malformed VarInt header as `compression-header`. API `frameViolations` increased by 3, payload violations stayed unchanged, no IP was auto-blocked, and shutdown was clean with no plugin exceptions. The 2.10.1 jar differs from 2.10.0 only in release metadata.

## Installation

### Paper/Folia 1.21.x and 26.x (zero dependencies)

1. Install Java 21 for 1.21.x or Java 25 for 26.x, and Paper/Folia 1.21.x/26.x.
2. Put `AegisPacketShield-2.31.0.jar` into `plugins/`.
3. Restart. Check the console for `enabled in native-netty mode`.

### Spigot/Purpur/Bukkit-based 1.21.x and 26.x with PacketEvents

1. Install Java 21 (1.21.x) or Java 25 (26.x) and your server core.
2. Put [PacketEvents 2.15.1+](https://modrinth.com/plugin/packetevents) into `plugins/`.
3. Put `AegisPacketShield-2.31.0.jar` into `plugins/` and restart.
4. Confirm the console reports `enabled in packetevents-compat mode`.

If PacketEvents is absent on a server that needs it, AegisPacketShield disables itself and prints the exact requirement.

Spigot 1.21.11 was validated with Java 21 and PacketEvents 2.15.1. Paper/Folia can force this runtime with `runtime-mode: packetevents`, or fall back to it if native startup fails. On 26.x, PacketEvents 2.15.1 passed the 17-check suite on Purpur 26.2–26.4 and Spigot 26.2/26.3 with `runtime-mode: auto`; 26.4.1 runs on Paper/Purpur/Spigot also passed but PacketEvents 2.15.1 reports 26.4.1 unsupported. PacketEvents must support your exact server build.

### Arclight NeoForge hybrid 1.21.1

1. Install Java 21, [PacketEvents 2.15.1+](https://modrinth.com/plugin/packetevents) and `AegisPacketShield-2.31.0.jar`; use a compatible NeoForge client.
2. Keep `runtime-mode: auto` (or `packetevents`). The startup log must report `initialized the PacketEvents compatibility runtime on Arclight 1.21.1`; native Netty is not used on Arclight.
3. Confirm `aps status` shows the joined player and `Item guard: enabled | Policy: structural`.

Validated on Arclight NeoForge 1.21.1-1.0.1 with NeoForge 21.1.192 and Create 6.0.6; see the hybrid compatibility note above for the exact 11/11 smoke scope and limitations.

## Commands

Main command `/aegisps` — aliases `/aps`, `/ag`.

| Command | Purpose | Permission |
|---|---|---|
| `/aps status` | TPS, sessions, protection state and counters | `aegisps.command.status` |
| `/aps gui` | Open the recent-violations and blocked-IPs GUI | `aegisps.command.status` |
| `/aps reload` | Reload config and messages | `aegisps.command.reload` |
| `/aps alerts` | Toggle alerts for yourself | `aegisps.alerts` |
| `/aps alerts history [page]` | List persisted security alerts (8 per page, newest first) | `aegisps.command.status` |
| `/aps banip <ip> [duration\|perm] [reason]` | Block an IP and kick matching sessions | `aegisps.command.banip` |
| `/aps unbanip <ip>` / `/aps listips [page]` | Manage/inspect the IP blocklist | `aegisps.command.banip` |
| `/aps strikes [page]` | List active escalating-block strikes (8 per page, highest strike count first) | `aegisps.command.status` |
| `/aps strikes clear [ip]` | Clear all or one IP's strike history without changing active IP blocks | `aegisps.command.banip` |
| `/aps why <ip>` | Diagnose whitelist/block/strike/recent-violation state for an IP or existing guard key | `aegisps.command.status` |
| `/aps violations [page]` | List recent in-memory content-free violations (8 per page, newest first) | `aegisps.command.status` |
| `/aps debug <player> [seconds]` | Content-free packet log for one player | `aegisps.command.debug` |
| `/aps panic [on\|off] [seconds]` | Reject new non-whitelisted connections; `off` also clears attack mode | `aegisps.command.panic` |

`aegisps.admin` grants all of the above by default (OP). `aegisps.bypass` (or `packet-guard.bypass-players`) exempts a trusted player from packet guard only; connection and frame limits still apply.

## Developer API

Add-ons can load the registered service with `Bukkit.getServicesManager().load(AegisPacketShieldApi.class)`:

```java
AegisPacketShieldApi api = Bukkit.getServicesManager().load(AegisPacketShieldApi.class);
AegisMetrics metrics = api.metrics();
AntiBotStatus antiBot = api.antiBotStatus();
BlocklistStatus blocklist = api.blocklistStatus();
ProxyStatus proxy = api.proxyStatus();
List<ViolationRecord> recent = api.recentViolations(20);
api.blockIp("203.0.113.7", Duration.ofMinutes(10), "Under attack");
api.clearStrikeHistory("203.0.113.7");
api.openHistoryGui(player);
```

All methods are thread-safe for async/Folia use. `antiBotStatus()` reports the current adaptive rate scale, tightenings and escalated blocks; `proxyStatus()` reports forwarding mode, trusted-rule count, resolved forwarded sessions and join denials; `strikes(int limit)` and `strikeStatus()` expose active strike entries and tracked/max/evicted counters; `blocklistStatus()` exposes active automatic/manual block counts, the configured automatic cap and cap evictions since startup; `clearStrikeHistory()` and `clearStrikeHistory(ip)` clear all or one guard key's strike history without lifting IP blocks. Manual block and strike-history mutations (`blockIp`, `unblockIp`, `clearStrikeHistory`) flush dirty YAML files synchronously; automatic updates remain coalesced for maintenance/shutdown. `/aps status` shows the same automatic-block cap line. The violation history keeps the latest 256 content-free packet/frame/compression violations in memory. `blockIp` does not kick sessions already online; use `/aps banip` for that. Full reference: [docs/API.md](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/docs/API.md).

## Defaults that work out of the box

- global concurrent connections `2000`; per-IP `6`;
- per-IP handshakes `2/s`, burst `4`; global `250/s`, burst `500`;
- attack mode after `25` global handshake rejections or `500` frame drops in `10s`, lasting `30s`;
- max decompressed frame `512 KiB`, max compressed payload `512 KiB` checked before zlib; frames `100/s`, burst `200`; bytes `512 KiB/s`, burst `2 MiB`;
- total packets `150/s`, burst `300`;
- command/tab rules are enabled with conservative defaults: anchored command prefixes such as `//calc`, `//eval`, HolographicDisplays `readtext`, `/pex promote`, Multiverse selector-exploit forms and `/$`; tab prefixes `//to`/`//calc `; tab substrings `targetoffset`/`for(`/`^(`. `/execute`, generic `/promote`/`/demote`, single-slash `/to `/`/calc ` and the broad `*.` tab pattern are deliberately not defaults; configure them if needed;
- builder/printer mode is enabled with `permission: "aegisps.builder"` (not part of `aegisps.admin`), `auto-detect: true`, `place-threshold: 10`, `window-seconds: 2`, `idle-seconds: 30`, `rate-multiplier: 4.0`; only the `use-item` bucket is relaxed;
- bedrock profile is enabled with `detect-floodgate: true`, `players: []`, `rate-multiplier: 2.0` (1.0–5.0); Floodgate is optional and loaded by reflection, and the explicit list works without it;
- per-family VL is configured with `violation-level.family-policies` overrides (`enabled`, `action: drop|kick`, `weight`, `min-vl`, `max-vl`, `episode-seconds`, `decay-seconds`, `punish-command`) for any rate family plus `total`, `frame-rate`, `frame-bytes`; defaults inherit global values and are independent per family;
- IP auto-block after `8` violations in `60s`, lasting `300s` (`block-on-packet-violation` is off by default);
- adaptive anti-bot tightens per-IP/per-session budgets in 5% steps down to `25%` under global pressure and recovers over `30s`; repeat auto-blocks grow by `2x` per offense, from the `300s` base up to `24h`, with strike history persisted in `block-strikes.yml` until it expires after `24h` or a manual unban, and capped by `max-strike-entries` (oldest guard keys evicted in batches);
- `proxy.use-forwarded-address` is `true` for configs created before 2.6.0 as well; it takes effect only with `connection-guard.behind-proxy: true`, and `proxy.trusted-proxies` starts empty (any peer; set an explicit list on exposed backends);
- Automatic block entries are additionally capped by `connection-guard.auto-block.max-entries` (default `50000`, range `100`–`10,000,000`): the oldest automatic blocks are evicted in batches to about 90% when exceeded, while manual and permanent blocks are never evicted; legacy entries without the `automatic` flag are inferred from their automatic reason strings.
- IP blocklist/whitelist, messages, strike history and alert history are stored in `plugins/AegisPacketShield/`.
- Alert history defaults to enabled with `14`-day retention and `5000` entries; `alerts.webhook-url` is empty (disabled) and accepts only absolute `http://`/`https://` URLs.

Full comments and tuning guidance are in the [README](https://github.com/YaroslavPetrushenko/AegisPacketShield#configuration) and [config.yml](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/src/main/resources/config.yml).

### Heavy mods, Geyser or schematic printers

Aggressive limits can annoy modded clients, Bedrock/Geyser players or builders. Test on staging, raise the relevant `rate-limits`/`payload-limits`, and grant `aegisps.bypass` or add names to `bypass-players` (packet guard only). Use `connection-guard.whitelist` only for addresses you control.

### Behind Velocity or BungeeCord

Keep volumetric DDoS protection, pre-login connection limits, attack mode and panic on the proxy/host, and configure the server's own forwarding first (Velocity modern forwarding is recommended; BungeeCord legacy forwarding is unsigned and needs a firewalled backend). Then set:

```yaml
connection-guard:
  behind-proxy: true
proxy:
  use-forwarded-address: true
  trusted-proxies:
    - 127.0.0.1
    - 10.0.0.0/8
```

Pre-login admission, handshake limits, global connection caps, IP bans, attack mode and panic are skipped for the proxy peer so it is never blocked as one IP; frame/packet guards keep running. When the peer is trusted and the server-forwarded address differs from the proxy address, that real client IP becomes the guard key after login for blocklist enforcement, `max-connections-per-ip` session limits, packet auto-blocks, `/aps banip`/`unbanip` eviction, alerts and debug logs. If the peer is not trusted or forwarding is indistinguishable/misconfigured, the session stays keyed by the proxy peer and `/aps status` reports zero resolved sessions. Denials run in `PlayerLoginEvent` where possible, with a next-region-tick fallback on Folia. `/aps status` and `api.proxyStatus()` expose the configuration and counters.

## Red-team tested

The native runtime was attacked as an external client on Paper 1.21.1 build 133:

- **28/28 network checks** — single-IP burst auto-block, slowloris, malformed/state-confused connections, a 700-source distributed handshake flood (attack mode activated, TPS stayed 20.00, working set grew about 3 MB), automatic recovery and IP-ban persistence across restart.
- **23/23 in-game protocol checks** — exact boundary tests for rename, brand, custom payload, books, command blocks, commands, tab-complete and container clicks; seven rate-limit families; 12-bot legitimate-rate mixed load with no false kicks.
- Red-team testing found and fixed two real bugs (nested movement-packet classification and the client-brand length limit). Both fixes are in 2.0.0 with regression tests.

Version 2.0.0 added the PacketEvents compatibility runtime; 2.1.0 added Folia support and native pre-zlib validation; 2.2.0 extended pre-zlib validation to compatibility mode; 2.3.0 made native Netty auto-selected on Paper/Folia. Historical suite results are in the README.

Version 2.4.0 adds the public `AegisPacketShieldApi` service, the bounded recent-violation history and the `/aps gui` operator menu. Live validation on the 2.4.0 build: 34 unit tests; the observability suite passed 11/11 on both Paper 1.21.11 and Folia 1.21.11 (service lookup, live metrics, violation history, block/isBlocked/blockedIps/unblock, GUI open and click re-render, clean stop and no plugin exceptions).

Version 2.5.0 adds adaptive anti-bot rate scaling and escalating auto-blocks. Live validation on the final 2.5.0 build: **49 unit tests** and **75/75** anti-bot checks across six runs — Paper 1.21.11 and Folia 1.21.11 native, plus Paper 1.21.11 forced onto the PacketEvents 2.15.1 runtime. Every runtime passed 11/11 adaptive checks (tightening, recovery, alert/status/API visibility) and 14/14 escalation checks (2s→6s→10s blocks, capped escalation counter, manual unban reset, clean stop and no plugin exceptions).

Version 2.6.0 adds proxy-aware real client identity behind Velocity/BungeeCord forwarding. Live validation on the final 2.6.0 build: **62 unit tests** and **127/127** proxy checks across five runs with Velocity 3.5.1 and Minecraft 1.21.11 — Paper native modern (29/29), Folia native modern (29/29), Paper PacketEvents runtime modern (29/29), Paper native legacy/BungeeCord-compatible forwarding (24/24), and Paper native with a `trusted-proxies` peer mismatch (16/16). Checks covered forwarded IP visibility, per-IP session limits, eviction of only the matching client, blocklist denial at login, packet-exploit auto-blocking of the real IP, API/status visibility, untrusted-peer rejection, clean shutdown and no plugin exceptions.

Version 2.7.0 added the reproducible Paper 1.21.11 benchmark suite (protection runtime unchanged from 2.6.0). Baseline: **62 unit tests**, **24/24 runs** on an i5-12400F / 32 GiB / Java 21 host with Aegis defaults. Under legitimate load both kept 8/8 clients with 0 disconnects; tick avg 2.41 ms (Aegis) vs 2.60 ms (vanilla). Under a 4-second packet flood Aegis disconnected 8/8 abusive clients vs 0, used 47.6% CPU vs 81.0% and held p95 to 5.40 vs 4.90 ms; the single ~682 ms tick max was Paper mass-disconnect cleanup (control: 687.9 ms vanilla, 646.6 ms Aegis). In a 2,000-connection handshake flood Aegis closed 1,337 connections before the grace point vs 0, at 69.3% CPU vs 60.4% and TPS ≈20. **LPX AntiPacketExploit was not run** (paid resource, no licensed jar); supply one with `--lpx-jar` to add it. Full report: `benchmarks/results/2026-12-28-paper-1.21.11/report.md`.

Version 2.9.0 fixes Paper/Folia 26.x packet accessors (`command()`, `lines()` as a list, `changedSlots()`) and expands live coverage across Paper 26.2, 26.3, 26.4, 26.4.1 and Folia 26.2, 26.3 (Java 25.0.5.1) to **102/102** checks: six payload families and two rate families per server, plus PacketEvents 2.15.1 on Paper 26.4 (**17/17**). Version 2.8.0 initially passed **84/84** startup, API, join and rename checks on the same servers.

Version 2.10.0 adds compatibility-core validation without changing the protection runtime from 2.9.0: **65 unit tests**; **15 fresh runs**, each **17/17** (**255/255** checks). Purpur 26.2–26.4 and Spigot 26.2/26.3 passed with `runtime-mode: auto` selecting PacketEvents 2.15.1. Twelve runs (**204 checks**, including six native Paper/Folia runs) are in configurations supported by PacketEvents 2.15.1; three 26.4.1 compatibility runs on Paper/Purpur/Spigot (**51 checks**) passed but are observations because PacketEvents 2.15.1 logs that 26.4.1 is unsupported. No distinct Spigot 26.4 artifact exists via BuildTools (rev 26.4 resolves to 26.4.1), and no Folia 26.4 build was published.

Version 2.10.1 adds live pre-zlib guard validation without changing the runtime from 2.10.0: **65 unit tests**; **4 fresh runs**, each **12/12** (**48/48** checks) on Paper 26.4.1, Folia 26.3, Purpur 26.4 and Spigot 26.3. The raw-frame suite covered a 10,000,000-byte decompression bomb compressed to 9,738 bytes, a 600,000-byte compressed body and a malformed compression header, with expected API violations and clean shutdown.

Version 2.11.0 adds persistent escalating-block strike history in `block-strikes.yml`: **67 unit tests** and **30/30** live restart checks — **15/15** on Paper 26.4.1 native and **15/15** on Purpur 26.4 with PacketEvents 2.15.1. Real packet exploits produced 1 s then 2 s auto-blocks; after a clean server restart the next offense produced a 4 s block, continuing from the persisted strike count. The file recorded 2 strikes after the first shutdown and 3 after the second; manual unban still clears the history. A hard crash before the 30-second maintenance flush can lose the newest strike update.

Version 2.12.0 extends the reproducible benchmark suite to **Paper 26.4.1 / Java 25** with an isolated test-only 26.x protocol client; protection runtime logic is unchanged from 2.11.0 and **67 unit tests** remain green. The clean-tree benchmark completed **24/24 runs** with no failures. Because Minecraft 26.x rejects more than one position packet per tick even on vanilla, its movement load uses rotation-only `look` packets. On 26.4.1: legitimate load kept 8/8 clients online with 0 disconnects; under a 500 look-packets/s flood Aegis disconnected 8/8 clients and reduced packets written to 760 vs 10,240, CPU to 23.1% vs 56.1% and tick p95 to 3.82 ms vs 4.47 ms; a 2,000-connection handshake flood closed 1,345 connections before grace vs 0, at 65.4% CPU vs 62.7% and TPS ≈20. The single ~75 ms packet-flood tick matched the mass-disconnect control (72.9 ms Aegis / 70.2 ms vanilla), not inspection cost. **LPX AntiPacketExploit was not run** (paid resource, no licensed jar); full report: `benchmarks/results/2026-12-28-paper-26.4.1/report.md`.

Version 2.13.0 bounds persistent escalating-block state with `anti-bot.max-strike-entries` (default 50,000, range 100–1,000,000). When exceeded, the oldest IP guard keys are evicted in batches down to about 90% of the cap; the cap applies to both the in-memory map and `block-strikes.yml`, survives restarts, and legacy anti-bot configs without the key use the default. **69 unit tests** cover the cap (150 keys with a cap of 100), oldest-entry eviction, persistence of retained entries and legacy config loading. No packet/frame/proxy/benchmark or adaptive-rate logic changed from 2.12.0.

Version 2.14.0 makes strike history operator-visible: `/aps strikes [page]` lists active guard keys (8 per page) ordered by strike count then recency with last-offense age, and its header shows tracked/max/evicted counts; `/aps status` adds the same strike-history counters. Expired entries are hidden, invalid page numbers are rejected, and help/tab-completion include the command. **70 unit tests** (snapshot ordering/expiry and eviction counting added) and **18/18 live smoke checks** — 9/9 on Paper 26.4.1 native and 9/9 on Purpur 26.4 auto-PacketEvents with seeded active/expired strike data.

Version 2.15.0 exposes the same strike observability through the public API. `strikes(int limit)` returns up to `limit` `StrikeInfo` entries ordered by strike count then recency; `strikeStatus()` returns tracked/max/evicted counters. Both are default interface methods for implementer compatibility and are overridden by the plugin service. **72 unit tests** (record validation added) and **8/8 live API smoke checks** — 4/4 on Paper 26.4.1 native and 4/4 on Purpur 26.4 auto-PacketEvents with seeded active/expired strike data. No packet/frame/proxy/benchmark or strike-policy semantics changed from 2.14.0.

Version 2.16.0 bounds automatic IP blocks with `connection-guard.auto-block.max-entries` (default 50,000, range 100–10,000,000). When active automatic entries exceed the cap, the oldest are evicted in a batch to about 90%; manual and permanent blocks are never evicted. `blocked-ips.yml` persists an `automatic` flag, legacy entries without it are inferred from automatic reason strings, and enforcement runs on auto-block creation, startup load, maintenance and `/aps reload`. **75 unit tests** cover cap eviction/persistence, legacy-flag inference and config defaults/ranges; **26/26 live startup cap checks** passed (13/13 Paper 26.4.1 native, 13/13 Purpur 26.4 auto-PacketEvents) with 130 legacy automatic blocks + 1 manual block at a limit of 100, leaving 90 automatic + 1 manual. No packet/frame/adaptive-rate/strike-policy/proxy/benchmark semantics changed from 2.15.0.

Version 2.17.0 exposes automatic-block cap state to operators. `/aps status` adds an `Auto-block cap:` line with active automatic/manual counts, the configured cap and automatic cap evictions since startup; `blocklistStatus()` returns the same data as `BlocklistStatus` (`activeEntries`, `automaticEntries`, `manualEntries`, `maxAutomaticEntries`, `automaticEvictions`) via a default API method. Only active, unexpired blocks are counted; the eviction counter resets on startup load and not on `/aps reload`. **76 unit tests** and **34/34 live API/status checks** (17/17 Paper 26.4.1 native, 17/17 Purpur 26.4 auto-PacketEvents) cover a cap of 100 with 130 legacy automatic + 1 manual block, showing 91 active / 90 automatic / 1 manual / 40 evictions and the matching `/aps status` line. No packet/frame/adaptive-rate/strike-policy/proxy/benchmark semantics changed from 2.16.0.

Version 2.18.0 adds decoded-payload limits for structure and jigsaw blocks: `structure-name-chars` (128), `structure-metadata-chars` (128), `jigsaw-name-chars` (128), `jigsaw-target-chars` (128), `jigsaw-pool-chars` (128) and `jigsaw-final-state-chars` (2048), all configurable and defaulted when absent from older configs. Both native and PacketEvents runtimes validate these fields before the vanilla handler. **79 unit tests** and **36/36 live packet checks** (12/12 each on Paper 26.4.1 native, Purpur 26.4 auto-PacketEvents and Paper 1.21.1 native) accepted boundary packets and kicked six oversized cases with `structure-name-length`, `structure-metadata-length`, `jigsaw-name-length`, `jigsaw-target-length`, `jigsaw-pool-length` and `jigsaw-final-state-length`; `/aps status` reported 6 payload violations and zero auto-blocks. No frame/connection/adaptive-rate/strike-policy/proxy/benchmark semantics changed from 2.17.0.

Version 2.19.0 adds strike-history clearing without lifting IP blocks. `/aps strikes clear [ip]` clears all entries or one IPv4/IPv6 guard key (permission `aegisps.command.banip`); API default methods `clearStrikeHistory()` (returns count) and `clearStrikeHistory(ipOrGuardKey)` (returns boolean) use the same policy. Active `blocked-ips.yml` entries stay untouched, and cleared history persists on the next maintenance/shutdown flush. **80 unit tests** and **58/58 live checks** (29/29 each on Paper 26.4.1 native and Purpur 26.4 auto-PacketEvents) covered IPv4/IPv6 clearing, single/all command and API paths, tab completion, help/status output, invalid/missing/extra arguments, persisted cleared strikes, preserved manual block and clean shutdown. No packet/frame/connection/adaptive-rate-policy/proxy/benchmark semantics changed from 2.18.0.

Version 2.20.0 adds decoded-payload limits for recipe IDs and cookie responses: `recipe-id-chars` (128), `cookie-key-chars` (128) and `cookie-payload-bytes` (5120), defaulted when absent from older configs. Recipe strings are checked on 1.21.x; 26.x numeric `RecipeDisplayId` values are accepted unchanged. Cookie key/payload are checked in both runtimes. **82 unit tests** and **26/26 live checks** (8/8 each on Paper 26.4.1 native and Purpur 26.4 auto-PacketEvents; 10/10 on Paper 1.21.1 native) verified over-limit kicks (`cookie-key-length`, `cookie-payload-length`, `place-recipe-length`, `recipe-book-length`), numeric 26.x recipe acceptance, boundary recipe acceptance at 128, lower-cap cookie payload rejection, zero auto-blocks and clean shutdown. No frame/connection/adaptive-rate/strike-policy/proxy/benchmark semantics changed from 2.19.0.

Version 2.21.0 adds `/aps why <ip>` diagnostics: normalized guard key, whitelist state, block source/reason/remaining duration, strike count/last-offense age, and recent in-memory violation count/latest check/age. It accepts IPv4/IPv6 literals or existing guard keys, tab-completes blocked and strike keys, and requires `aegisps.command.status`. **82 unit tests** and **40/40 live checks** (20/20 each on Paper 26.4.1 native and Purpur 26.4 auto-PacketEvents) verified manual/automatic/whitelisted blocks, strikes, IPv6 normalization, a real `rename-item-length` violation, tab completion, help/usage/invalid-IP output and clean shutdown. No packet/frame/connection/adaptive-rate/strike-policy/proxy/benchmark semantics changed from 2.20.0.

Version 2.22.0 makes manual/API mutations durable immediately: `/aps banip`, `/aps unbanip`, `/aps strikes clear`, `/aps reload`, `blockIp`, `unblockIp` and `clearStrikeHistory` flush dirty `blocked-ips.yml`/`block-strikes.yml` synchronously; automatic updates remain coalesced. **82 unit tests** and **26/26 live checks** (13/13 each on Paper 26.4.1 native and Purpur 26.4 auto-PacketEvents) verified API/command block and strike writes were on disk before shutdown, with clean shutdowns. No packet/frame/connection/adaptive-rate-policy/strike-policy/proxy/benchmark semantics changed from 2.21.0.

Version 2.23.0 adds `/aps violations [page]`: console/HTTP-less access to the bounded 256-entry content-free violation history, 8 per page and newest first, showing age, player, guard key, check and content-free detail. **82 unit tests** and **48/48 live checks** (24/24 each on Paper 26.4.1 native and Purpur 26.4 auto-PacketEvents) verified ten real `rename-item-length` violations across page 1 and page 2, initial empty state, invalid-page handling, help text and clean shutdown. No packet/frame/connection/adaptive-rate-policy/strike-policy/proxy/benchmark semantics changed from 2.22.0.

Version 2.24.0 adds a per-session Violation Level (VL) for rate limits, matching LPX's publicly described goal of accurate spam-packet counting without false flags. Excess rate packets/frames are dropped and add 1 VL; VL decays by 1 every `decay-seconds`; the session is kicked only at `kick-at` (default 5 VL / 30 s). Payload/oversize/pre-zlib violations remain immediate kicks; `enabled: false` restores immediate rate kicks. **85 unit tests** and **18/18 live checks** (9/9 each on Paper 26.4.1 native and Purpur 26.4 auto-PacketEvents) verified below-threshold survival, decay, kick on the fifth VL, immediate payload kick, status counters, zero auto-blocks and clean shutdown. This intentionally changes rate-kick timing from 2.23.0.

Version 2.25.0 fixes the 2.24.0 VL count so a lag burst cannot add several VL at once. VL now advances by at most 1 per `episode-seconds` (default 1 s), however many dropped packets a single burst contains; decay remains one point per `decay-seconds`, and the drop is the protection while `kick-at` is session hygiene. **87 unit tests** and **24/24 live checks** (12/12 each on Paper 26.4.1 native and Purpur 26.4 auto-PacketEvents 2.15.1) verified that a 10-packet burst with 8 dropped packets stays at VL 1 and alive, later episodes raise VL to 4 and stay alive, a decay followed by another episode stays below the kick threshold, and one more episode reaches VL 5 and kicks with `packet-rate:rename-item`; payload violations still kick immediately, `/aps status` reports 21 rate and 1 payload violation with zero auto-blocks, and shutdowns are clean. This intentionally changes rate-kick timing and configuration from 2.24.0.

Version 2.26.0 adds a persisted alert journal and optional Discord-compatible webhook. Accepted alerts are written to `alerts-history.log` (default 14 days / 5000 entries, with batch eviction) and listed by `/aps alerts history [page]`; the webhook is asynchronous, queue-bounded, retried a limited number of times and never logs the secret URL. **99 unit tests** and **42/42 live checks** (21/21 each on Paper 1.21.1 native and Paper 1.21.1 forced onto PacketEvents 2.15.1) verified a real payload kick, one local webhook with expected JSON and `allowed_mentions.parse: []`, no secret URL in the server log, one persisted history record and command output before and after a clean restart, no webhook resend after restart, and no plugin errors. This alert-only release did not re-run 26.x or Purpur; packet/VL semantics are unchanged from 2.25.0.

Version 2.27.0 adds command and tab-completion content rules (`packet-guard.command-rules`), closing G6. Anchored command prefixes and literal tab prefixes/substrings match case-insensitively; commands normalize whitespace/leading slash while tab trailing spaces stay significant. Matches kick with `command-denied` or `command-suggestion-denied`; details contain only the matched rule, never the submitted command text. Defaults exclude `/execute`, generic `/promote`/`/demote`, single-slash `/to `/`/calc ` and the broad `*.` pattern. **107 unit tests** and **32/32 live checks** (16/16 each on Paper 1.21.1 native and PacketEvents 2.15.1) verified tab and command kicks, allowed command survival, configured player bypass, `/aps violations` and status counters, two persisted rule alerts with no command text, and clean shutdown. The test used zero alert cooldown to deliver both alerts; 26.x and Purpur were not re-run and other semantics are unchanged from 2.26.0.

Version 2.28.0 adds builder/printer mode, closing G3. `aegisps.builder` gives manual mode; auto-detection activates after 10 block placements in 2 s and stays active for 30 s after the last placement. Only the per-session `use-item` bucket is multiplied (default 4x); total-packet, frame, byte, payload and command/tab limits remain active. Automatic activation emits one `builder` alert, `/aps status` shows active sessions and the use-item cap, and `api.builderStatus()` returns the snapshot. **115 unit tests** and **24/24 live checks** (12/12 each on Paper 1.21.1 native and PacketEvents 2.15.1) verified initial status, auto activation after real `block_place` packets, zero rate violations for a relaxed six-packet burst, a bounded overflow (16 rate violations while the client survived one VL episode), builder alert history, idle expiry and clean shutdown. The live test shortened threshold/idle and the use-item bucket to prove both relaxation and the cap; 26.x and Purpur were not re-run and other semantics are unchanged from 2.27.0.

Version 2.29.0 adds the Geyser/Floodgate Bedrock profile, closing G4. Floodgate-detected players and explicit `players` names get per-session frame/byte/packet-family rate scaling (default 2x, range 1–5) including the builder bucket, while payload, command, hard size, pre-login/IP/global and attack-mode limits stay unchanged. `api.bedrockStatus()` and `/aps status` expose Floodgate availability and active sessions. **120 unit tests** and **28/28 live checks** (14/14 each on Paper 1.21.1 native and PacketEvents 2.15.1) verified the explicit-list path: a normal Java client's six placements produced 4 rate violations, a listed Bedrock client's eight placements produced none against the 4x-scaled burst, ten more placements produced ten additional violations while the client survived, active-session counts rose and cleared, and shutdowns were clean. The live environment had no Floodgate plugin, so status correctly showed `API: unavailable`; a real Geyser client was not available. 26.x and Purpur were not re-run.

Version 2.30.0 adds per-family Violation Level policies, closing G2. Each of the 34 rate families plus `total`, `frame-rate` and `frame-bytes` has an independent episode-gated level with `enabled`, `action: drop|kick`, `weight`, `min-vl`, `max-vl`, episode/decay timing and optional `punish-command`. Defaults inherit global `kick-at`/episode/decay with drop weight 1/min 1 and no punish command; `enabled: false` removes that rate bucket, `action: kick` disconnects on first excess, and a configured punish command runs as console after a policy kick using only `%player%`/`%check%`. **130 unit tests** and **22/22 live checks** (11/11 each on Paper 1.21.1 native and PacketEvents 2.15.1) verified a `use-item` override (`weight 2`, `min-vl 2`, `max-vl 4`, `punish-command`): six real placements produced four violations and stayed below threshold, a later episode kicked with `packet-rate:use-item`, the punish command ran, `/aps status`/`/aps violations` reflected the kick and shutdowns were clean. This intentionally replaces the shared 2.29.0 session counter with per-family trackers; 26.x and Purpur were not re-run.

Version 2.31.0 adds the item/NBT decode guard, closing G1. `packet-guard.item-guard` enforces a raw `max-item-packet-bytes` cap (default 65536) before native decoder or PacketEvents item-wrapper decode, offers `item-decoding-policy: structural` (default, no stripping), `creative` and `all`, and recursively enforces item depth/count, component count, NBT depth/elements, list/array and profile limits after decode. **148 unit tests** and **46/46 live checks** (23/23 each on Paper 1.21.1 native and PacketEvents 2.15.1) verified legitimate creative-slot and window-click packets stayed connected; oversized/depth/element/list/profile/components/nested-item payloads kicked with the expected `item-packet-bytes`, `item-nbt-depth`, `item-nbt-elements`, `item-list-elements`, `item-profile-properties`, `item-profile-bytes`, `item-components` and `item-depth` checks; `/aps status`/`/aps violations` counted 9 structural violations; reload to `creative` denied creative-slot but accepted a click; reload to `all` denied both; `itemViolations=12` and `itemDecodeDenials=3`; shutdowns were clean. The separate G1 decoder corpus (predecode-cap and structural-depth waves) runs on both runtimes with a latency probe and guard-on/guard-off comparison in `benchmarks/results/2027-01-01-g1/`. The released 2.31.0 jar also passed **11/11** Arclight NeoForge 1.21.1 hybrid smoke checks with a real NeoForge client in `packetevents-compat` mode. This release did not re-run 26.x or Purpur live.

A detailed public-evidence comparison with LPX — including where Aegis leads, the gaps that remain (byte-band/flood conditions, window/creative anomaly checks, heavy-packet forensic logging, legacy versions and independent maturity evidence) and a prioritized closure plan — is in [LPX_COMPARISON.md](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/LPX_COMPARISON.md).

Read the [full validation and setup guide](https://github.com/YaroslavPetrushenko/AegisPacketShield#security-validation).

## Honest scope: what this plugin does not do

- **It is not an L3/L4 DDoS mitigation appliance.** It cannot stop UDP floods, SYN floods or link saturation. Use host firewall/scrubbing or a protected proxy for volumetric attacks.
- **PacketEvents mode is application-layer and post-decode.** Connections are admitted on the first handshake packet, and packets have already passed through Netty/Minecraft decoding; rejected clients received a minimal pipeline. Both runtimes check compressed/declared sizes before zlib; native Paper/Folia additionally rejects connections before a decoder exists and runs its frame guard before packet decoding. On compatibility runtimes pre-zlib detection depends on the Paper compression event or PacketEvents' outbound `SET_COMPRESSION` event; if a custom fork changes either path, the post-decompression guard remains active.
- **Payload checks on future versions are best-effort** until PacketEvents supports those protocol changes; a wrapper failure passes the packet through with a warning while rate and size limits remain active.
- **Adaptive anti-bot is pressure-based, not a CAPTCHA or behavioural bot detector.** A burst of legitimate reconnects can temporarily tighten limits for everyone, while a distributed low-and-slow botnet below global thresholds can still look like normal traffic. Tune `anti-bot` thresholds on staging; escalation strikes are persisted in `block-strikes.yml` and expire after the memory window, while a manual unban clears them. `max-strike-entries` evicts the oldest guard keys when the state grows too large. A hard crash before the next maintenance/shutdown flush can lose the newest strike update.
- **Automatic IP blocks are capped separately from manual blocks.** When `connection-guard.auto-block.max-entries` is exceeded, the oldest automatic entries are evicted in batches to about 90% of the cap, so an evicted IP is blocked again if it keeps attacking; manual and permanent blocks are never evicted. Delete or edit `blocked-ips.yml` only while the server is stopped.
- **Alert history and webhook delivery are best-effort.** History writes are asynchronous with a bounded queue, retention and entry caps; a hard crash may lose the newest queued record. The webhook has a 64-entry queue, three limited attempts and no custom proxy; prolonged outages drop alerts instead of blocking the server. The default 14-day history stores generated player/IP/check/detail metadata (never chat, commands or book text); tune or disable `alerts.history`. Treat `alerts.webhook-url` as a secret — logs omit it.
- **Command and tab-completion rules are literal policy checks, not an anti-cheat.** A match drops the packet and kicks immediately; broad custom patterns can affect legitimate commands or tab completion, so test on staging and use the packet-guard bypass only for trusted operators. `/execute`, generic `/promote`/`/demote`, single-slash `/to `/`/calc ` and `*.` are not defaults. Violation details contain only the matched rule, never the submitted command text.
- **Builder/printer mode relaxes only the `use-item` bucket, not a bypass.** It never increases total-packet, frame, byte, payload or command limits, and adaptive pressure still scales the builder bucket down. Auto-detection can be triggered by a malicious builder, giving that session the configured multiplier on placements during the idle window; keep the multiplier modest or set `auto-detect: false` and grant `aegisps.builder` manually. The permission is not a child of `aegisps.admin`; builder state is in-memory and per-session.
- **Bedrock profile detection and scaling are best-effort.** Floodgate is optional and loaded by reflection; if its API is missing, unloaded or changed, lookup fails closed to the normal Java profile, and the explicit case-insensitive `players` list is the fallback. The multiplier scales only per-session frame/byte/packet-family budgets (including the builder bucket); payload/command/hard-size checks, pre-login admission, IP/global limits and attack mode stay unchanged. A Bedrock attacker still gets a bounded multiplier, not a bypass.
- **Per-family VL is a behavior change from 2.29.0.** Families no longer share one session counter; mixed-family events do not sum toward one threshold, while a single-family lag burst still adds at most one weighted episode award. Policies are admin-authored: `enabled: false` removes a rate bucket, `action: kick` disconnects on first excess, and `punish-command` executes as console with `%player%`/`%check%` (never player detail or chat text). Validate custom policies/punish commands on staging; `violation-level.enabled: false` restores immediate kicks for enabled rate policies.
- **Item/NBT guard is a bounded structural defense.** `structural` decodes packets below `max-item-packet-bytes` before recursive checks; `creative`/`all` deny item packets before decode and can cause item ghosting. The guard inspects serverbound creative-slot and container-click items only, is bypassed by `aegisps.bypass`/`bypass-players`, and is not an item-content allowlist or anti-cheat. G1 live tests used Paper 1.21.1 native and forced PacketEvents 2.15.1; 26.x/Purpur were not rerun live, though Paper 26.4.1 decoder/component shapes were inspected and unit-tested.
- **Proxy support relies on the server's forwarding implementation and starts at login.** The plugin does not parse Velocity/BungeeCord handshakes itself; behind-proxy pre-login admission, handshake limits and attack mode are skipped, so keep connection-flood protection on the proxy/host. Velocity modern forwarding is HMAC-verified by Paper, while BungeeCord legacy forwarding is unsigned: firewall the backend and set `proxy.trusted-proxies`. An empty list trusts any peer; if forwarding is misconfigured or the client address equals the proxy peer, per-client IP checks stay disabled and `/aps status` reports zero resolved sessions.
- **A distributed low-and-slow attack below thresholds** looks like legitimate traffic to counters. Tune limits and keep upstream protection.
- **Not an anti-cheat** and not a replacement for item/NBT exploit audits or server permission reviews.
- **Native runtime is validated on Paper 1.21.1/1.21.4/1.21.8/1.21.11/26.1.2 and 26.2–26.4.1, and Folia 1.21.11/26.1.2/26.2/26.3.** Compatibility mode is validated on Purpur 26.2–26.4.1, Spigot 26.2/26.3/26.4.1 and forced PacketEvents on Paper 26.4/26.4.1 (see the matrix above). On 26.2–26.4.1 live checks cover startup/API, real joins, six payload families and two rate families; pre-zlib hostile frames were added on four representative builds in 2.10.1; some payload boundaries remain unit-tested. No Folia 26.4 build and no distinct Spigot 26.4 build were available, and other Bukkit-based forks were not individually tested. PacketEvents 2.15.1 reports 26.4.1 unsupported, so 26.4.1 compatibility results are best-effort observations. Other Paper/Folia versions attempt native in `auto` mode and fall back to PacketEvents if installed; Spigot, Purpur and Bukkit-based cores use PacketEvents.
- **Arclight NeoForge hybrid is validated through PacketEvents compatibility mode only.** Native injection targets Paper/Folia and is not used on Arclight. The 11/11 smoke covered startup/lifecycle, real NeoForge client join, session binding (`Online: 1`, `Active sessions: 1`), play-packet inspection, status commands, clean shutdown and absence of Aegis/PacketEvents errors on Arclight NeoForge 1.21.1-1.0.1 + NeoForge 21.1.192 + PacketEvents 2.15.1 + Create 6.0.6. The full hostile G1 payload matrix and 26.x Arclight were not rerun, and a vanilla-only protocol client did not complete NeoForge configuration; use a matching NeoForge client.
- **Comparative benchmarks cover one Paper 1.21.11 profile (Java 21, `position` movement load), one Paper 26.4.1 profile (Java 25, `look` movement load) and a dedicated G1 Paper 1.21.1 decoder-latency corpus** on a shared host with synthetic offline clients. They are not a universal throughput ranking, do not measure Folia/Spigot/Purpur performance, and include LPX only when the operator supplies a licensed jar.

## Links

- [Source code, full docs and configuration reference](https://github.com/YaroslavPetrushenko/AegisPacketShield)
- [Issue tracker](https://github.com/YaroslavPetrushenko/AegisPacketShield/issues)
- [Latest release](https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/latest)
- [License](https://github.com/YaroslavPetrushenko/AegisPacketShield/blob/main/LICENSE) — source-available, all rights reserved. Code is public for viewing only; reuse requires prior written permission. Releases published before this change remain under MIT for those releases.

Built for server owners who are tired of choosing between lag, crashes and guesswork.
