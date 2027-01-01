# Security Policy

## Supported versions

| Version | Supported server | Status |
|---|---|---|
| 2.31.0 native | Paper 1.21.x/26.x (tested Paper 1.21.1/1.21.4/1.21.8/1.21.11/26.1.2/26.2/26.3/26.4/26.4.1) and Folia 1.21.x/26.x (tested Folia 1.21.11/26.1.2/26.2/26.3; no Folia 26.4 build); Java 21 for 1.21.x or Java 25 for 26.x | Supported; item/NBT decode guard with pre-decode raw cap/policy and recursive post-decode budgets; live-tested on Paper 1.21.1 native |
| 2.31.0 compatibility | Spigot 1.21.x/26.x (tested Spigot 1.21.1/1.21.11/26.1.2 and 26.2/26.3), Purpur 26.x (tested 26.2–26.4), other Bukkit-based 1.21.x/26.1.2, Arclight NeoForge 1.21.1 hybrid (smoke-tested), plus forced/fallback Paper/Folia, with PacketEvents 2.15.1+ (Java 21 or Java 25 for 26.x) | Supported; item/NBT decode guard and decode policy live-tested on Paper 1.21.1 with PacketEvents 2.15.1; Arclight hybrid smoke passed 11/11 with a real NeoForge client |
| 2.30.0 | Same supported cores as 2.31.0 | Superseded; per-family VL policies, but no item/NBT decode guard |
| 2.29.0 | Same supported cores as 2.31.0 | Superseded; shared session VL, Bedrock profile only |
| 2.28.0 | Same supported cores as 2.31.0 | Superseded; builder/printer mode, but no Geyser/Floodgate Bedrock profile |
| 2.27.0 | Same supported cores as 2.31.0 | Superseded; command/tab content rules, but no builder/printer mode |
| 2.26.0 | Same supported cores as 2.31.0 | Superseded; adds persisted alert history/webhook but no command/tab-completion content rules |
| 2.25.0 | Same supported cores as 2.31.0 | Superseded; episode-based rate VL, but no persisted alert history or webhook |
| 2.24.0 | Same supported cores as 2.25.0 | Superseded; packet-count VL let a lag burst add several VL and cause a false kick |
| 2.23.0 | Same supported cores as 2.24.0 | Superseded; rate violations kick on first excess packet/frame |
| 2.22.0 | Same supported cores as 2.23.0 | Superseded; no `/aps violations` history command |
| 2.21.0 | Same supported cores as 2.22.0 | Superseded; manual/API mutations wait for maintenance/shutdown flush |
| 2.20.0 | Same supported cores as 2.21.0 | Superseded; no `/aps why` diagnostics |
| 2.19.0 | Same supported cores as 2.20.0 | Superseded; no recipe/cookie decoded-payload limits |
| 2.18.0 | Same supported cores as 2.19.0 | Superseded; no strike-history clear command or API |
| 2.17.0 | Same supported cores as 2.18.0 | Superseded; no structure/jigsaw payload field limits |
| 2.16.0 | Same supported cores as 2.17.0 | Superseded; no blocklist composition API or auto-block cap status line |
| 2.15.0 | Same supported cores as 2.16.0 | Superseded; no cap on automatic IP block entries |
| 2.14.0 | Same supported cores as 2.15.0 | Superseded; no public strike-history API |
| 2.13.0 | Same supported cores as 2.14.0 | Superseded; no `/aps strikes` command or strike status counters |
| 2.12.0 | Same supported cores as 2.13.0 | Superseded; no `max-strike-entries` bound |
| 2.11.0 | Same supported cores as 2.12.0 | Superseded; no Paper 26.4.1 benchmark profile |
| 2.10.1 | Same supported cores as 2.11.0 | Superseded; no persistent escalating strike history or pre-zlib live validation |
| 2.10.0 | Same supported cores as 2.10.1 | Superseded; no 26.x pre-zlib live validation suite |
| 2.9.0 | Same supported cores as 2.10.0 except compatibility cores only listed through 26.1.2 | Superseded; includes the 26.x packet-accessor fixes, no compatibility-core 26.x validation |
| 2.8.0 | Same supported cores as 2.9.0 | Superseded; no 26.x packet-accessor fixes or expanded payload/rate validation |
| 2.7.0 | Same supported cores as 2.8.0 | Superseded; no 26.2–26.4.1 live validation matrix |
| 2.6.0 | Same supported cores as 2.7.0 | Superseded; same protection logic, no benchmark suite or 26.2+ validation |
| 2.5.0 | Same supported cores as 2.6.0 | Superseded; no proxy-aware client identity |
| 2.4.0 | Same supported cores as 2.5.0 | Superseded; no adaptive anti-bot or proxy identity |
| 2.3.0 | Same supported cores as 2.4.0 | Superseded; no public API, history GUI or adaptive anti-bot |
| 2.2.0 | Paper/Folia/Purpur/Spigot/Bukkit-based 1.21.x and 26.1.2 with PacketEvents 2.15.1+ | Superseded; pre-zlib guard compatibility layer |
| 2.1.0 | Same compatibility matrix as 2.2.0 | Superseded; pre-zlib guard was native-only |
| 2.0.0 | Paper/Purpur/Spigot/Bukkit 1.21.x and 26.1.2 with PacketEvents 2.15.1+ | Superseded; prior release remains under MIT |
| 1.0.1 | Paper 1.21.1 (Java 21) | Superseded |
| Anything else | Unlisted server versions/loaders or cores whose exact version PacketEvents 2.15.1 does not support | Not supported |

AegisPacketShield's native runtime relies on Paper/Folia's Mojang-mapped Netty pipeline names and server
packet accessors. It refuses to start if the native pipeline hook cannot be installed. Both runtimes
install a guard before zlib decompression when compression is negotiated; malformed compression
headers and oversized compressed or declared decompressed frames are rejected before decompression.
Native Paper/Folia follows Paper's compression event; the compatibility runtime follows that event too,
or PacketEvents' outbound `SET_COMPRESSION` event on Spigot/Bukkit. The PacketEvents compatibility runtime
relies on PacketEvents 2.15.1+ for protocol mapping; a wrapper failure passes that packet through with a
rate-limited warning while rate limits and packet-size limits remain active. On Folia, alerts and player
kicks are dispatched through region/entity schedulers. Missing PacketEvents on a compatibility-only
server fails closed; the native runtime needs no external plugin.

Version 2.4.0 registers an in-process public API service and adds a read-only history GUI. The API
returns content-free violation metadata, counters and the IP blocklist; it never exposes chat,
command, book or sign contents. Any plugin loaded on the server can obtain the API through Bukkit's
`ServicesManager`, so only install plugins you trust. The GUI requires `aegisps.command.status`;
clicks and drags in it are cancelled and it never edits player inventories.

Version 2.5.0 adds an adaptive anti-bot layer and escalating auto-blocks. The adaptive scale is
computed from global-bucket rejection pressure and can tighten legitimate players during a burst of
reconnects; it is not a bot-detection CAPTCHA and does not change maximum frame or payload sizes.
Escalated auto-block durations multiply repeat offenses for one IP guard key up to the configured
cap; manual unban clears that key's strikes. Review the anti-bot section before deploying on shared
NAT or very large legitimate reconnect waves.

Version 2.6.0 adds proxy-aware client identity behind Velocity/BungeeCord forwarding. The plugin does
not verify forwarding itself: it uses the address the server has already accepted and only when the
TCP peer matches `proxy.trusted-proxies` (or the list is empty) and the address differs from the peer.
Velocity modern forwarding is HMAC-verified by Paper; legacy BungeeCord-compatible forwarding is
unsigned. Restrict the backend port to the proxy at the firewall and set explicit `trusted-proxies`.
An empty trusted list trusts any TCP peer as a forwarding source, so backend exposure can let direct
clients spoof an IP if the server's legacy forwarding is enabled. Pre-login admission, handshake
limits, attack mode and panic remain bypassed for the proxy peer; keep those controls on the proxy or
host. A per-client session limit is only for logged-in players; a denied forwarded login may cause
the proxy to show a generic backend-disconnect screen instead of the configured kick text.
Live proxy validation used Paper 1.21.11 and Folia 1.21.11 with Velocity 3.5.1 (modern and
BungeeCord-compatible legacy forwarding, native and PacketEvents 2.15.1 runtimes), not every server
version in the matrix.

Version 2.7.0 adds a reproducible benchmark suite under `benchmarks/` and does not change the
protection runtime from 2.6.0. Benchmark results are host-specific synthetic measurements, not a
security certification or universal performance ranking. The harness never downloads LPX
AntiPacketExploit; a licensed official jar must be supplied explicitly, and the committed baseline
report marks LPX as not run.

Version 2.8.0 adds live compatibility validation for Paper 26.2/26.3/26.4/26.4.1 and Folia
26.2/26.3 on Java 25.0.5.1 and does not change the protection runtime from 2.7.0/2.6.0. Each of the
six servers passed startup/native runtime, API, `/aps status`, blocklist, status-ping, real join,
normal position and oversized `rename-item-length` checks with clean shutdown. The full multi-family
payload suite remains validated through 26.1.2. No Folia 26.4 build was published, and
Spigot/Purpur/Bukkit 26.2+ was not tested.

Version 2.9.0 fixes packet inspection on Paper/Folia 26.x after Mojang changed three accessors:
command suggestions now use `command()` (legacy `getCommand()` still supported), sign updates
return lines as a list through `lines()` (legacy arrays still supported), and container clicks use
`changedSlots()` (legacy getter still supported). The fixes are covered by unit tests and live
payload/rate probes. On Java 25.0.5.1, Paper 26.2/26.3/26.4/26.4.1 and Folia 26.2/26.3 each
passed 17/17 checks (102/102 total), including six payload families and two rate families with API
counter verification and clean shutdown. Forced PacketEvents 2.15.1 compatibility passed 17/17 on
Paper 26.4; PacketEvents 2.15.1 itself declares 26.4.1 unsupported, so that combination remains
best-effort. Some wire-level payload boundaries cannot be generated by a valid 26.x client and
stay unit-tested. No Folia 26.4/26.4.1 build or Spigot/Purpur/Bukkit 26.2+ server was tested.

Version 2.10.0 adds live compatibility-core validation without changing the protection runtime from
2.9.0. On Java 25.0.5.1, Purpur 26.2/26.3/26.4/26.4.1 and Spigot 26.2/26.3/26.4.1 each passed the
17-check payload/rate suite with `runtime-mode: auto` selecting PacketEvents 2.15.1. Spigot 26.4
and 26.4.1 resolve to the same BuildTools artifact, so no distinct Spigot 26.4 build exists. The
compatibility runs on 26.4.1 passed 17/17, but PacketEvents 2.15.1 itself reports 26.4.1 unsupported;
those results are observations rather than supported claims. Across 15 final-build runs (six native
Paper/Folia, two forced PacketEvents on Paper, four Purpur auto, three Spigot auto) all 255 checks
passed. Twelve runs (204 checks) are in PacketEvents-supported configurations; the three 26.4.1
compatibility runs (51 checks) are observations. No other Bukkit-based fork was individually tested.

Version 2.10.1 adds live pre-zlib guard validation on 26.x and does not change the protection runtime
from 2.10.0. Raw hostile frames were sent after a real protocol join on compression-enabled servers.
Paper 26.4.1 and Folia 26.3 (native), plus Purpur 26.4 and Spigot 26.3 (auto PacketEvents),
each passed 12/12 checks (48/48 total). The frames were a 10,000,000-byte decompression bomb
compressed to 9,738 bytes (`decompressed-frame-size`), a 600,000-byte compressed body
(`compressed-frame-size`) and a malformed VarInt header (`compression-header`). Every run confirmed
`frameViolations` increased by 3, payload violations were unchanged, no IP was auto-blocked, the
server stopped cleanly and no plugin exceptions occurred. PacketEvents 2.15.1 supports the selected
26.3/26.4 compatibility builds; its 26.4.1 limitation remains in effect.

Version 2.11.0 persists escalating auto-block strike history in `block-strikes.yml` across restarts.
The file is written atomically during the 30-second maintenance task or clean shutdown and loaded at
runtime startup; entries older than `anti-bot.block-memory-seconds` are ignored, and a manual unban
forgets that guard key's strikes. The file contains IP guard keys and strike timestamps, not player
content. A hard crash before a flush can lose the newest strike update. On the final 2.11.0 build:
**67 unit tests**; live restart validation passed **15/15** on Paper 26.4.1 (native) and **15/15** on
Purpur 26.4 (auto PacketEvents), with auto-block durations escalating 1s → 2s → restart → 4s.

Version 2.12.0 adds a reproducible Paper 26.4.1 / Java 25 benchmark profile and reports
the clean-tree comparative baseline (24/24 runs). It does not change the protection
runtime from 2.11.0; the 67 unit tests and earlier functional, pre-zlib and persistence
validation remain applicable. Benchmark results are host-specific synthetic measurements,
not a security certification; a direct LPX comparison still requires a licensed jar.

Version 2.13.0 bounds persistent escalating-block strike state with
`anti-bot.max-strike-entries` (default 50,000, range 100–1,000,000). When the cap is
exceeded, the oldest guard keys are evicted in batches down to about 90% of the cap,
preventing an attacker using many unique IPs from growing memory or
`block-strikes.yml` without bound. Both native and compatibility runtimes use the
same policy; legacy anti-bot configs without the key load with the default. The
69 unit tests include cap enforcement, oldest-entry eviction, persisted-retained
entry checks and invalid-cap validation. No packet, frame, proxy or benchmark
logic changed from 2.12.0.

Version 2.14.0 exposes the persisted strike state to operators through
`/aps strikes [page]` (active guard keys, strike counts, last-offense age,
tracked/max/evicted totals) and a strike-history counter line in `/aps status`.
Expired entries are hidden and invalid page numbers are rejected. No protection
policy, packet, frame, proxy or benchmark logic changed from 2.13.0. **70 unit
tests** pass; the command was live-smoke-tested 9/9 on Paper 26.4.1 native and
9/9 on Purpur 26.4 with PacketEvents 2.15.1 using pre-seeded active and expired
strike entries.

Version 2.15.0 exposes persistent strike state through the public API:
`strikes(int limit)` returns active `StrikeInfo` entries ordered by strike count
and recency, and `strikeStatus()` returns tracked/max/evicted counters. Both are
default interface methods for implementer compatibility. They read only the
bounded in-memory policy and never perform file I/O. **72 unit tests** pass; live
API smoke passed 4/4 on Paper 26.4.1 native and 4/4 on Purpur 26.4 with
PacketEvents 2.15.1 using seeded active and expired strike entries. No protection
policy, packet, frame, proxy or benchmark logic changed from 2.14.0.

Version 2.16.0 bounds the persistent IP blocklist for automatic defense
entries. `connection-guard.auto-block.max-entries` (default 50,000, range
100–10,000,000) caps active automatic blocks in memory and `blocked-ips.yml`;
when exceeded, the oldest automatic entries are evicted in a batch down to
about 90% of the cap. Manual and permanent blocks are never evicted. The file
persists an `automatic` flag; legacy entries without it are inferred from the
known automatic reason strings. Enforcement runs when an auto-block is created,
at startup, during maintenance and on reload. **75 unit tests** pass; **26/26**
live startup cap checks passed on Paper 26.4.1 native (13/13) and Purpur 26.4
with PacketEvents 2.15.1 (13/13) using a seeded blocklist with 130 legacy
automatic blocks and one manual block at a limit of 100. No packet, frame,
adaptive-rate, strike-policy, proxy or benchmark logic changed from 2.15.0.

Version 2.17.0 exposes automatic-block cap state to operators. `/aps status`
adds an `Auto-block cap:` line with active automatic/manual counts, the
configured `connection-guard.auto-block.max-entries` and automatic cap
evictions since startup. `api.blocklistStatus()` returns an immutable
`BlocklistStatus` snapshot and is a default method, preserving compatibility for
existing implementers; the inactive snapshot is all zeros. Only active,
unexpired blocks are counted, and the eviction counter resets when the runtime
loads the blocklist at startup (not on `/aps reload`). **76 unit tests** pass;
**34/34 live API/status checks** passed on Paper 26.4.1 native (17/17) and
Purpur 26.4 with PacketEvents 2.15.1 (17/17). With 130 legacy automatic blocks
and one manual block at a cap of 100, the API returned 91 active, 90 automatic,
1 manual, cap 100 and 40 evictions, `/aps status` showed
`Auto-block cap: 90/100 automatic entries, 1 manual, 40 evicted since startup`,
and persisted YAML retained 90 automatic + 1 manual with the newest automatic
entry present and the oldest removed. No packet, frame, adaptive-rate,
strike-policy, proxy or benchmark logic changed from 2.16.0.

Version 2.18.0 adds configurable decoded-payload checks for structure and jigsaw
blocks: `structure-name-chars` (default 128),
`structure-metadata-chars` (default 128), `jigsaw-name-chars` (128),
`jigsaw-target-chars` (128), `jigsaw-pool-chars` (128) and
`jigsaw-final-state-chars` (default 2048). Native reflection and PacketEvents
wrappers enforce the same limits before the vanilla handler; older configs
without these keys use the defaults. **79 unit tests** pass, including
legacy/record accessors, both validator paths, config fallback and range
validation. **36/36 live real-packet checks** passed on the final build:
12/12 each on Paper 26.4.1 native (Java 25), Purpur 26.4 auto PacketEvents 2.15.1
(Java 25) and Paper 1.21.1 native (Java 21). Each run accepted boundary packets
and kicked six oversized packets with the expected check names (using
`structure-metadata-chars: 64` in the smoke config so the 65-character metadata
packet reached the plugin instead of the vanilla 128-character decoder);
`/aps status` reported 6 payload violations and zero auto-blocks. No frame,
connection, adaptive-rate, strike-policy, proxy or benchmark logic changed from
2.17.0.

Version 2.19.0 adds explicit strike-history clearing without lifting IP blocks:
`/aps strikes clear [ip]` (permission `aegisps.command.banip`) and the API
methods `clearStrikeHistory()` / `clearStrikeHistory(ipOrGuardKey)`. The API
methods are defaults for implementer compatibility; inputs are normalized like
other IP APIs, and only the in-memory bounded strike map is mutated.
`blocked-ips.yml` and active blocks are unchanged. Cleared history persists on
the next maintenance/shutdown flush. **80 unit tests** pass; **58/58 live
checks** passed on the final build, 29/29 on Paper 26.4.1 native and 29/29 on
Purpur 26.4 auto PacketEvents 2.15.1. With four seeded strike entries
(including an IPv6 `/64` guard key) and one manual block, live checks covered
single/all clearing through API and command, tab completion, help/status
output, empty/invalid/missing/extra-argument responses, cleared persisted
strike YAML, preserved manual block and clean shutdown. No packet, frame,
connection, adaptive-rate-policy, proxy or benchmark logic changed from 2.18.0.

Version 2.20.0 extends decoded-payload checks to cookie responses and recipe
IDs. New `packet-guard.payload-limits` keys/defaults are
`recipe-id-chars` (128), `cookie-key-chars` (128) and
`cookie-payload-bytes` (5120). Native reflection supports legacy getters and
newer record accessors, including 1.21.x `ResourceLocation` recipe IDs and
26.x numeric `RecipeDisplayId` values (numeric fields are accepted unchanged).
PacketEvents wrappers use the equivalent fields and skip absent string recipe
keys on 26.x; cookie key/payload are checked in both runtimes. **82 unit tests**
pass, including recipe/cookie boundaries, both validators, config fallback and
range errors. **26/26 live checks** passed on the final build: 8/8 on Paper
26.4.1 native, 8/8 on Purpur 26.4 auto PacketEvents 2.15.1 and 10/10 on Paper
1.21.1 native. With smoke `cookie-payload-bytes: 64`, cookie key 129 and
payload 65 were kicked on all three; 1.21.1 place-recipe/recipe-book 129 were
kicked while boundary 128 was accepted; 26.x numeric recipe packets were
accepted; `/aps status` reported the expected 2 or 4 payload violations, zero
auto-blocks and clean shutdowns. An unsolicited cookie boundary response is
disconnected by vanilla as `unexpected_query_response`, so cookie boundary
128/5120 acceptance is unit-tested while live checks verify over-limit
interception. No frame, connection, adaptive-rate, strike-policy, proxy or
benchmark logic changed from 2.19.0.

Version 2.21.0 adds read-only `/aps why <ip>` diagnostics. The command
normalizes an IPv4/IPv6 literal or accepts an existing guard key, then shows
the guard key, whitelist state, active block source/reason/remaining duration,
strike count and last-offense age, and recent in-memory violation
count/latest check/age. It requires `aegisps.command.status`; help and
tab-completion (blocked and strike keys) include it, and invalid input/usage
are handled. **82 unit tests** pass; **40/40 live checks** passed on the final
build, 20/20 on Paper 26.4.1 native and 20/20 on Purpur 26.4 auto PacketEvents
2.15.1. With seeded manual, automatic and whitelisted blocks, three strike
entries including IPv6 `/64`, and a real `rename-item-length` violation, the
diagnostics matched all cases, tab completion/help/usage/invalid-IP output
worked, and shutdowns were clean. No packet, frame, connection,
adaptive-rate, strike-policy, proxy or benchmark logic changed from 2.20.0.

Version 2.22.0 makes manual command and API mutations durable immediately.
`/aps banip`, `/aps unbanip`, `/aps strikes clear`, `/aps reload`,
`api.blockIp(...)`, `api.unblockIp(...)` and `api.clearStrikeHistory(...)`
synchronously flush dirty `blocked-ips.yml` / `block-strikes.yml` before
returning. Automatic updates remain coalesced and flush on maintenance and
shutdown, preserving their existing performance path. **82 unit tests** pass;
**26/26 live checks** passed on the final build, 13/13 on Paper 26.4.1 native
and 13/13 on Purpur 26.4 auto PacketEvents 2.15.1. With four seeded strikes the
probe read the YAML files immediately after API block/unblock, command
ban/unban, API/command single strike clear and API all-strike clear; each
mutation was visible on disk before shutdown, with clean shutdowns and no
plugin errors. No packet, frame, connection, adaptive-rate-policy,
strike-policy, proxy or benchmark semantics changed from 2.21.0.

Version 2.23.0 adds `/aps violations [page]`, exposing the same bounded
256-record content-free violation history as the public API and GUI to console
operators, 8 entries per page and newest first with age, player, IP guard key,
check and content-free detail. It requires `aegisps.command.status`; invalid
pages and an empty history have distinct replies, and help lists the command.
**82 unit tests** pass; **48/48 live checks** passed on the final build, 24/24
on Paper 26.4.1 native and 24/24 on Purpur 26.4 auto PacketEvents 2.15.1. Ten
real `rename-item-length` violations verified initial empty state, page 1 with
the newest 8 entries in order, page 2 with the oldest 2 entries, invalid-page
handling, help output and clean shutdowns without plugin errors. No packet,
frame, connection, adaptive-rate-policy, strike-policy, proxy or benchmark
semantics changed from 2.22.0.

Version 2.24.0 adds a per-session Violation Level (VL) for rate limits. Excess
rate-limited packets/frames are dropped and add 1 VL; 1 VL decays every
`decay-seconds` without another violation; the session is kicked only when VL
reaches `kick-at` (default 5 VL, 30 s decay). Payload, oversized-frame and
malformed pre-zlib violations remain immediate kicks. `violation-level.enabled:
false` restores immediate rate kicks, and configs without the section use the
new defaults. **85 unit tests** pass, including RateViolationLevel
accumulation/cap/decay/reset and config defaults/fallback/range validation.
**18/18 live checks** passed on the final build: 9/9 on Paper 26.4.1 native and
9/9 on Purpur 26.4 auto PacketEvents 2.15.1. With excess valid `name_item`
packets, the session stayed alive below the threshold, stayed below after a
1.4 s decay interval plus three more excess packets, then was kicked on the
fifth accumulated VL with `packet-rate:rename-item`; a payload violation still
kicked immediately with `rename-item-length`. `/aps status` reported 6 rate
violations, 1 payload violation, zero auto-blocks, and shutdowns were clean.
This intentionally changes rate-kick timing from 2.23.0; payload/oversize/
pre-zlib checks remain immediate.

Version 2.25.0 fixes the route to the false kick that VL was meant to prevent:
charging one VL per dropped packet meant a single lag burst of five dropped
packets reached `kick-at`. VL is now episode-based, at most one point per
`episode-seconds` (default 1 s) regardless of burst size; decay remains one
point per `decay-seconds`. Dropping excess packets is the protection and the
kick threshold is session hygiene. **87 unit tests** pass; **24/24 live checks**
passed on the final build, 12/12 on Paper 26.4.1 native and 12/12 on Purpur
26.4 auto PacketEvents 2.15.1. With a near-zero `rename-item` rate and burst 2,
a 10-packet burst dropped 8 packets but awarded only 1 VL and stayed alive;
later episodes reached VL 4 and stayed alive; decay plus another episode stayed
below the kick threshold; the next episode reached VL 5 and kicked with
`packet-rate:rename-item`. A payload violation still kicked immediately with
`rename-item-length`; `/aps status` showed 21 rate violations, 1 payload
violation and zero auto-blocks, with clean shutdowns. This intentionally changes
rate-kick timing and adds `packet-guard.violation-level.episode-seconds` from
2.24.0; payload/oversize/pre-zlib checks are unchanged.

Version 2.26.0 adds a bounded persisted alert journal and optional
Discord-compatible webhook. Accepted alerts (after `alerts.cooldown-seconds`,
with suppressed counts folded into the next delivered alert) are appended to
`alerts-history.log`, retained for 14 days and capped at 5000 entries by
default, and listed by `/aps alerts history [page]` with 8 entries per page.
The webhook is a daemon worker with a 64-notification queue, 3s connect / 5s
request timeouts, at most three attempts with 300/600 ms backoff for transport
errors, HTTP 429 and 5xx, and no retry for other non-2xx responses. The URL is
treated as a secret and is never written to logs; failures log only a class
name or HTTP status. `alerts.history.enabled: false` stops collection while
existing records remain viewable until retention prunes them.

**99 unit tests** pass. **42/42 live checks** pass on the final build:
21/21 on Paper 1.21.1 native and 21/21 on Paper 1.21.1 forced onto
PacketEvents 2.15.1. Each run triggered a real `rename-item-length` payload
kick, received exactly one loopback webhook with `application/json`, expected
check text and `allowed_mentions.parse: []`, confirmed the secret webhook path
was absent from the server log, saw one record through `/aps alerts history`
and in `alerts-history.log`, then observed the same single record after a clean
restart with no webhook resend. Both runs shut down cleanly without plugin
errors. This alert-only release did not re-run 26.x or Purpur and does not
change packet, frame, VL, adaptive-rate, strike or proxy semantics from 2.25.0.
Alert history/webhook delivery is best-effort (asynchronous bounded queues; no
guaranteed delivery), and the default history stores generated player/IP/check
metadata for 14 days; tune or disable it according to your retention policy.

Version 2.27.0 adds command and tab-completion content rules under
`packet-guard.command-rules`: anchored slash-command prefixes and literal
case-insensitive tab prefixes/substrings. Command matching normalizes case,
collapses whitespace and supplies a missing leading slash; tab trailing spaces
are significant. A match cancels the packet and kicks with `command-denied` or
`command-suggestion-denied`. Details contain only the matched rule, not the
submitted command text, so alerts, violation history and `alerts-history.log`
stay content-free. `aegisps.bypass` and `bypass-players` skip the rules along
with the rest of packet guard. Defaults are intentionally narrow and exclude
`/execute`, generic `/promote`/`/demote`, single-slash `/to `/`/calc ` and the
broad `*.` tab pattern; these are opt-in for operators who accept the added
false-positive risk.

**107 unit tests** pass (8 new). **32/32 live checks** pass on the final build:
16/16 on Paper 1.21.1 native and 16/16 on Paper 1.21.1 forced onto PacketEvents
2.15.1. Each run verified a tab-complete `//calc …` kick with
`command-suggestion-denied` and the expected prefix detail, a `chat_command`
matching `/mv help ^` kicked with `command-denied`, an allowed `/list` command
and tab completion staying connected, and the configured bypass player able to
send blocked command/tab traffic without a kick. `/aps violations` showed two
entries with both checks and no secret command argument; `/aps status` reported
2 payload violations; `alerts-history.log` contained exactly two rule alerts and
no player command text; only those two kick alerts were delivered. Both runs
shut down cleanly with no plugin errors. The test config used
`alerts.cooldown-seconds: 0.0` so both alerts were delivered and recorded. This
command-rule-only release did not re-run 26.x or Purpur and does not change
packet, frame, VL, adaptive-rate, strike, proxy or alert-journal semantics from
2.26.0.

Version 2.28.0 adds builder/printer mode under `packet-guard.builder-mode`.
Manual mode requires the new `aegisps.builder` permission (default false, not
inherited from `aegisps.admin`). Auto-detection activates after
`place-threshold` block-placement packets inside `window-seconds` and stays
active for `idle-seconds` after the last placement. While active, only the
per-session `use-item` token bucket is multiplied by `rate-multiplier`
(default 4.0, range 1.0–20.0); total-packet, frame, byte, payload and
command/tab limits stay enforced, and adaptive pressure still scales the
builder bucket down. Automatic activation emits one `builder` alert;
`/aps status` and `builderStatus()` expose active session counts.

**115 unit tests** pass (8 new). **24/24 live checks** pass on the final build:
12/12 on Paper 1.21.1 native and 12/12 on Paper 1.21.1 forced onto PacketEvents
2.15.1. Live tests used a 3-placement threshold, 2 s idle expiry and
`use-item: { rate: 0.0001, burst: 2 }` with `rate-multiplier: 4.0` to prove both
relaxation and the cap. Each run verified zero active sessions initially, auto
activation after six real `block_place` packets with zero rate violations and an
active-session count of 1, a bounded overflow producing 16 rate violations while
the client stayed connected in one VL episode, one `builder` alert with the real
player name, idle expiry to zero active sessions, clean shutdown and no plugin
errors. This builder-mode-only release did not re-run 26.x or Purpur and does
not change other semantics from 2.27.0. Builder mode is a bounded relaxation,
not a bypass; auto-detection can be triggered by a malicious builder and the
multiplier is configurable.

Version 2.29.0 adds the optional Geyser/Floodgate Bedrock profile under
`packet-guard.bedrock-profile`. Floodgate API detection is loaded by reflection
and fails closed to the normal Java profile when the plugin/API is absent;
explicit case-insensitive `players` names work without Floodgate. A profiled
session receives a per-session frame, byte, total-packet and packet-family rate
multiplier (default 2.0, range 1.0–5.0), including the builder bucket; payload,
command, hard size, pre-login admission, IP/global and attack-mode controls are
not scaled. `/aps status` and `bedrockStatus()` expose Floodgate availability
and active profiled sessions.

**120 unit tests** pass (5 new). **28/28 live checks** pass on the final build:
14/14 on Paper 1.21.1 native and 14/14 on Paper 1.21.1 forced onto PacketEvents
2.15.1. The live config explicitly listed the test Bedrock player, disabled
builder mode, used `use-item` burst 2 and a 4.0 profile multiplier. Each run
verified initial status (profile enabled, detection enabled, Floodgate API
unavailable, 400% rate scale, zero active sessions), a regular Java client's
six placements yielding 4 rate violations while it stayed connected, the listed
Bedrock client showing one active profiled session, eight placements with no
additional violations against the scaled burst of 8, ten more placements adding
ten violations (14 total) while the client stayed connected in one VL episode,
the session count clearing on disconnect, clean shutdown and no plugin errors.
The explicit-list path was live-tested; no real Geyser/Floodgate client was
available. This profile-only release did not re-run 26.x or Purpur and did not
change other semantics from 2.28.0.

Version 2.30.0 adds per-family Violation Level policies under
`packet-guard.violation-level.family-policies`. The 34 rate families plus
`total`, `frame-rate` and `frame-bytes` now have independent episode-gated
levels; optional overrides set `enabled`, `action` (`drop` or `kick`),
`weight`, `min-vl`, `max-vl`, `episode-seconds`, `decay-seconds` and
`punish-command`. `enabled: false` removes that family's rate bucket,
`action: kick` disconnects on first excess, and a configured punish command
runs as console after a policy kick with only `%player%` and `%check%`
expanded in a single pass (no player detail/chat content, no placeholder
re-expansion). Invalid/unknown families or fields, invalid actions, min>max,
out-of-range values and multiline/super-long commands fail closed.

**130 unit tests** pass (10 new). **22/22 live checks** pass on the final build:
11/11 on Paper 1.21.1 native and 11/11 on Paper 1.21.1 forced onto PacketEvents
2.15.1. Live config used `use-item` burst 2/rate 0.0001/s with a family override
`weight: 2`, `min-vl: 2`, `max-vl: 4` and
`punish-command: "say PUNISH %player% %check%"`. Each run verified six
placements produced four violations while the family stayed below `max-vl` and
the client stayed connected; a later episode reached `max-vl` and kicked with
`packet-rate:use-item`; the punish command ran as
`say PUNISH PolicyProbe packet-rate:use-item`; `/aps status` counted five rate
violations; `/aps violations` recorded the family kick; shutdowns were clean
with no plugin errors. `action: kick`, `enabled: false`, per-family decay and
other families are unit-tested. This policy-only release did not re-run 26.x or
Purpur and changes VL aggregation from the shared 2.29.0 session counter to
independent per-family counters by design. No generated images were uploaded to
Modrinth; the description remains text-only.

Version 2.31.0 adds the `packet-guard.item-guard` item/NBT decode guard
(closing G1). Native mode installs a pre-decode handler after decompression and
immediately before Paper/Folia's packet decoder; PacketEvents mode applies the
same raw cap/policy before Aegis constructs an item wrapper. `max-item-packet-bytes`
(default 65536) bounds raw creative-slot and container-click packets before
decode. The default `item-decoding-policy: structural` then recursively checks
decoded items for depth (4), count (1458), components per item (128), NBT depth
(64), NBT elements per packet (1800), list/array entries (256), profile
properties (16) and profile bytes (8192), plus fail-closed malformed/cyclic
graphs. `creative` additionally denies every creative-slot packet before
decode; `all` denies creative-slot and container-click packets. Those opt-in
policies can cause item ghosting; `structural` is the no-stripping default.
Strict config validation rejects unknown policies/ranges/missing keys with
exact YAML paths; legacy configs without the section use the safe defaults.
`itemViolations`/`itemDecodeDenials` are exposed in `AegisMetrics` and
`/aps status` (`Item guard:`); checks are recorded in `/aps violations`.

**148 unit tests** pass (18 new). **46/46 live checks** pass on the final
2.31.0 build: 23/23 on Paper 1.21.1 native Netty and 23/23 on Paper 1.21.1
forced onto PacketEvents 2.15.1. Each run verified legitimate creative-slot
and window-click packets remained connected; real oversized/depth/element/
list/profile/components/nested-item payloads kicked with the expected
`item-*` checks (`item-packet-bytes`, `item-nbt-depth`, `item-nbt-elements`,
`item-list-elements`, `item-profile-properties`, `item-profile-bytes`,
`item-components`, `item-depth`); `/aps status` reported 9 structural
violations and `/aps violations` listed them; reload to `creative` denied a
creative-slot packet but accepted a click; reload to `all` denied both;
`itemViolations=12`, `itemDecodeDenials=3`; shutdowns were clean with no Aegis
plugin errors. The G1 corpus on the final jar is documented in
`benchmarks/results/2027-01-01-g1/report.md`; guard-on stayed within the
documented p99 <= 50 ms and max <= 250 ms latency budget (native p99/max
0.29/0.57 ms predecode and 9.58/27.58 ms structural; PacketEvents
0.63/1.13 ms and 0.31/12.87 ms) while rejecting every corpus client with its
expected check; guard-off predecode reached native p99/max 103.48/121.28 ms
and PacketEvents 62.42/79.13 ms. 26.x/Purpur were not live-rerun for
this release; Paper 26.4.1 decoder/component class shapes were inspected and
their reflection paths unit-tested. No generated images were uploaded to
Modrinth; the description remains text-only.

**Arclight NeoForge hybrid smoke:** the released 2.31.0 jar was additionally
checked on Arclight NeoForge 1.21.1-1.0.1 (`arclight-1.21.1-1.0.1-8ec9529`,
NeoForge 21.1.192) with PacketEvents 2.15.1 and Create 6.0.6 loaded. Aegis
auto-selected `packetevents-compat` (no native Netty hook) and passed **11/11**
checks: Arclight/NeoForge load, PacketEvents load, compatibility mode, status
`Item guard:` line, a real NeoForge client (`CreateAeronautical`) joined,
session binding (`Online: 1 | Active sessions: 1`), play packets inspected
(28 → 31), packet counter increase, clean shutdown exit 0, no Aegis/
PacketEvents errors (unrelated PacketEvents update-check HTTP 403 ignored), and
the server join log. This smoke covered startup/lifecycle, real client join,
session binding, play-packet inspection and clean shutdown; it did not rerun
the full hostile item/NBT payload matrix on Arclight. A vanilla-only protocol
client did not complete NeoForge configuration in this test; use a compatible
NeoForge client. Native injection is Paper/Folia-only.

## Reporting a vulnerability

Please **do not open a public issue** for a security problem.

Use GitHub's private vulnerability reporting:

1. Open <https://github.com/YaroslavPetrushenko/AegisPacketShield/security/advisories/new>.
2. Describe the affected version, server build, Java version, full plugin list and reproduction
   steps at a high level.
3. Include the smallest log excerpt that demonstrates the problem. Remove player IPs, tokens and
   other personal data before posting.

You can expect an initial acknowledgement within a few days. Please allow time for a fix and a
coordinated release before public disclosure.

## In scope

- Bypasses or crashes of `connection-guard`, `frame-guard` or `packet-guard` on the tested native
  Paper/Folia builds or the PacketEvents compatibility runtime.
- Bypasses, crashes, free-token grants or unbounded growth in the adaptive anti-bot controller,
  token-bucket reconfiguration or escalating-block policy.
- Bypasses or crashes in forwarded client identity resolution, trusted-proxy matching, login-time
  blocklist/session-limit enforcement, or the next-tick Folia fallback.
- Ways to make the plugin fail open during startup, `/aps reload`, `attack mode`, `panic mode` or
  IP blocking.
- Unbounded memory, disk or CPU growth caused by a remote client through the plugin's own logic.
- Permission bypasses in `/aegisps` / `/aps` commands, the history GUI or alert delivery.
- Injection or content leakage through alerts, kick screens, debug logs, persisted files, the public
  API or the history GUI.

## Out of scope

- Volumetric L3/L4 DDoS, SYN/UDP floods and link saturation. A Minecraft plugin cannot stop these;
  use upstream firewall/scrubbing or a protected proxy.
- Bypasses that require operator access, a malicious plugin, a leaked Modrinth/GitHub token or
  editing the server files.
- False positives from deliberately aggressive configuration.
- Vulnerabilities in Paper, Netty, Velocity/BungeeCord, Geyser or other plugins. Report those to
  their respective projects.
- Social engineering and denial-of-service against the project's own GitHub/Modrinth accounts.

## Hardening checklist

- Keep `behind-proxy: false` on directly exposed servers. Set it to `true` only when a proxy is in
  front, and put upstream DDoS protection and rate limits on that proxy/host.
- On a proxied backend, configure server-side forwarding, firewall the backend port to the proxy,
  and set `proxy.trusted-proxies` to the proxy peer IPs/CIDRs. Use Velocity modern forwarding where
  possible; never expose a backend with legacy BungeeCord forwarding enabled to untrusted peers.
- Only add IPs you control to `connection-guard.whitelist`; whitelisted addresses bypass connection
  limits and attack mode.
- Leave `auto-block.block-on-packet-violation` off on networks with shared NAT unless you accept
  that innocent players behind the same address may be blocked.
- Tune `anti-bot.min-rate-scale`, `saturation-points` and `recovery-seconds` on staging: a reconnect
  storm can tighten limits for legitimate players. Review `escalation-multiplier` and
  `max-block-seconds` if many players share one IP.
- Review `config.yml` after every update, run `/aps reload` and check `/aps status`.
- Do not expose RCON or the server console; use a strong RCON password and firewall rules if RCON
  is enabled.
- Keep `messages.yml` free of secrets. Debug logs contain player names, IP guard keys and packet
  metadata; delete old files under `plugins/AegisPacketShield/logs/` when no longer needed.
- Treat `alerts.webhook-url` as a credential: it embeds the webhook token and is never logged by
  the plugin, but anyone who can read `config.yml` or the Discord channel can use it. Restrict
  config-file access, rotate the webhook if exposed, and restrict `alerts-history.log` access:
  it retains generated player, IP guard key, check and detail metadata for 14 days by default.
- Review custom `packet-guard.command-rules` on staging before production. These are literal
  kick-on-match rules, not an anti-cheat; broad prefixes/substrings can affect legitimate commands
  or tab completion. Keep `aegisps.bypass`/`bypass-players` limited to trusted operators, and do not
  add `/execute` or short generic patterns unless your server's command policy requires them.
- Grant `aegisps.builder` only to trusted builders. Review `rate-multiplier`, `place-threshold`,
  `window-seconds` and `idle-seconds` before enabling auto-detection broadly; a malicious builder
  can trigger auto mode, gaining the configured multiplier on `use-item` during the idle window
  while all other limits stay active. Set `auto-detect: false` to require the permission only.
- Keep `packet-guard.bedrock-profile.rate-multiplier` modest (the default is 2.0) and review the
  explicit `players` list: any player using a listed name gets the per-session scaling. Floodgate
  detection fails closed to normal Java limits if its API is missing or unavailable; no pre-login
  or IP/global protection is relaxed by this profile.
- Review `packet-guard.violation-level.family-policies` on staging. `enabled: false` removes that
  rate limit, `action: kick` disconnects on first excess, and `punish-command` executes as the
  console with only `%player%`/`%check%` expanded. Treat these policies as privileged configuration:
  a careless punish command or disabled family weakens protection for every player.
- Review `packet-guard.item-guard` on staging. `item-decoding-policy: creative` or `all` deliberately
  denies item packets before decode and can cause item ghosting; the default `structural` mode does
  not strip items but still decodes packets under `max-item-packet-bytes` before recursive checks.
  Raise that cap only after measuring latency, and remember the whole packet-guard (including the
  item guard) is bypassed by `aegisps.bypass`/`bypass-players`.
