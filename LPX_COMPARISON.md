# AegisPacketShield vs LPX AntiPacketExploit: public-evidence comparison

**Document date:** 2027-01-01

**AegisPacketShield baseline:** 2.31.0 — `AegisPacketShield-2.31.0.jar`, 369,490 bytes, SHA-256 `753a0034218125f0a5f2195a47b0038b83659f34b4a7f13291c1896ee60ce11c`

**LPX public baseline:** archived BuiltByBit overview of v3.7.7 (17 December 2025) and the public `config.yml` gist linked from that page (gist updated 24 September 2026)

**Nature of this document:** comparison of **public descriptions, public configuration and this repository's implementation**. It is not a code-level audit of LPX, not a licensed-jar test and not a head-to-head benchmark.

No LPX jar, leaked build or decompiled code was downloaded or inspected. The comparison deliberately separates:

- what LPX publicly **states or exposes in its public config**;
- what AegisPacketShield **implements and tests in this repository**;
- what remains **unknown or unverified** without a legally licensed LPX jar and vendor cooperation.

“Not documented” below means **not found in the reviewed public materials**. It is not proof that LPX has no such code. Conversely, a vendor claim is not proof that a feature works under every lag, exploit or load scenario.

---

## 1. Short answer

AegisPacketShield 2.31.0 is **not a strict superset of LPX today**, and the available public evidence does **not** justify a blanket claim that Aegis is more secure or faster than LPX.

What the public evidence supports:

- **Aegis is substantially broader outside the packet checker itself.** It adds application-layer connection admission, per-IP/global limits, an adaptive anti-bot controller, attack and panic modes, proxy-forwarded client identity, persistent block/strike state, a documented public API and a much larger operator command set.
- **Aegis's rate Violation Level (VL) fix directly answers the lag-burst flaw.** At most one VL per `episode-seconds` prevents a single burst of dropped packets from turning into several VLs. The 2.25.0 behavior is specified, unit-tested and live-tested on Paper and Purpur. LPX publicly claims an accurate spam-packet counter and a VL system that prevents false flags for lagging players, but its public material does not disclose the exact accounting algorithm.
- **Aegis closes the persistent-alert and webhook gap (G5) in 2.26.0.** Generated alerts are retained in a bounded, age-pruned `alerts-history.log`, listed by `/aps alerts history [page]`, and optionally mirrored to a Discord-compatible webhook with queue caps, limited retries and secret-safe logging. LPX still offers richer per-check alert metadata/hover and free-form webhook templating.
- **Aegis closes the command/tab-rule gap (G6) in 2.27.0.** Anchored command prefixes and literal tab prefixes/substrings are editable, case-insensitive and content-free in violation details. LPX's public tab/command checks still expose additional character sets and broader bundled patterns, but Aegis now has the core deny-list surface with a tested bypass and conservative defaults.
- **Aegis closes the builder/printer false-kick gap (G3) in 2.28.0.** Manual `aegisps.builder` permission or a bounded auto-detect placement burst multiplies only the per-session `use-item` bucket for an idle window; total/frame/byte/payload/command limits stay active, auto activation alerts, and `builderStatus()` exposes active sessions. LPX still advertises a dedicated Printer API and broader place-specific checks.
- **Aegis closes the Bedrock-profile gap (G4) in 2.29.0.** Optional Floodgate API detection (reflection-loaded, fail-closed) and an explicit name list give only per-session frame/byte/packet-family rates a bounded multiplier; payload/command/hard-size checks, pre-login admission and IP/global limits stay active. `/aps status` and `bedrockStatus()` show Floodgate availability and active sessions. No live Geyser/Floodgate client was available, so the explicit-list path was live-tested.
- **Aegis closes the per-family VL policy gap (G2) in 2.30.0.** The 34 rate families plus `total`, `frame-rate` and `frame-bytes` have independent episode-gated levels with overrides for enabled, drop/kick action, weight, min/max VL, timing and a safe `punish-command`. `action: kick`, disabled families and mixed-family independence are tested. LPX still spans more check types and exposes richer buffer/byte-band policy (G7/G8 remain).
- **Aegis closes the item/NBT decode-protection gap (G1) in 2.31.0.** `packet-guard.item-guard` adds a raw pre-decode item-packet cap and explicit `structural`/`creative`/`all` policy on both runtimes, plus recursive post-decode item depth/count, component count, NBT depth/elements, list/array and profile budgets. The default `structural` path is tested without item stripping/ghosting; opt-in `creative`/`all` deny item packets before decode with documented ghosting trade-offs. The G1 decoder corpus measures event-loop latency with guard-on and guard-off baselines. LPX still documents more item-content heuristics and undisclosed decode-suppression internals (G8 remains); no licensed LPX jar was compared.
- **LPX is visibly deeper in fine-grained packet inspection.** Its public config shows 12 check families and 50 named check blocks (49 enabled by default), including dedicated Netty/item/NBT, window, creative, placement, position, tab-completion, blocked-command and recipe checks. It also exposes per-check `enabled`, `punish`, `min-vl`, `max-vl` and `punish-commands`.
- **LPX still leads in AxiomPaper handling, forensic packet logging, historical compatibility (1.8+, Java 17+) and market maturity.** Aegis does not yet have a documented equivalent for several of those; LPX also retains a broader Printer API and place-specific check set.
- **Aegis leads in deployment openness and operational ownership.** LPX is a paid, per-network, boot-licensed product; Aegis builds are free to use on Minecraft servers, need no license server, run native on Paper/Folia without PacketEvents, and ship with source available plus a reproducible test/benchmark suite. Aegis is **source-available, all rights reserved, not open source** (see `LICENSE`), so it should not be described as an open-source alternative.

**Verdict by area:**

| Area | Public-evidence edge |
|---|---|
| Connection admission, anti-bot, proxy-aware IP identity, panic/attack mode | **Aegis** |
| Explicit lag-burst VL accounting and reproducible validation | **Aegis** on specification and evidence; LPX makes a similar claim |
| Per-family VL policy, weights and punish commands | **Aegis G2 delivered (2.30.0)**; LPX adds broader buffer/byte-band tuning across all checks |
| Window/creative anomaly checks and item-content heuristics | **LPX** (G8) |
| Item/NBT decode guard and recursive structural budgets | **Aegis G1 delivered (2.31.0)**; LPX still adds state-specific decode suppression/exemptions and richer item-content checks |
| Deep packet forensics and heavy-packet logging | **LPX** |
| Payload breadth | **Mixed** — both now document structural item/NBT checks; Aegis adds explicit pre-decode cap/policy and recursive budgets, LPX adds broader item-content heuristics |
| Builder/printer false-kick mitigation | **Aegis G3 delivered (2.28.0)**; LPX retains a Printer API and broader place checks |
| Geyser/Bedrock profile | **Aegis G4 delivered (2.29.0)**; LPX keeps a direct `options.geyser` toggle, Aegis uses Floodgate detection/explicit names and scales session budgets |
| AxiomPaper compatibility | **LPX** |
| Legacy Minecraft/Java and dependency-free Spigot/Purpur support | **LPX** |
| Operator commands, public API, test transparency, reproducible benchmarks | **Aegis** |
| Privacy, bounded logs and no license dependency | **Aegis** |
| Maturity, update history, third-party reviews and production track record | **LPX** |
| Head-to-head runtime security or performance | **Not established** |

The goal of surpassing LPX remains active. Section 10 converts the gaps into a prioritized closure plan with acceptance checks.

---

## 2. Evidence base

### 2.1 LPX sources

1. **Archived official BuiltByBit product page**, snapshot 17 December 2025:
   <https://web.archive.org/web/20251217062110/https://builtbybit.com/resources/lpx-antipacketexploit.15709/>.
   The live page returned Cloudflare HTTP 403 to automated retrieval on 2026-12-28, so the archived official page is the primary overview source.
   The snapshot shows:
   - LPX AntiPacketExploit **v3.7.7**;
   - **166 updates** and **153 reviews** on the resource tabs;
   - **$19.97** at the “Buy a license now” block;
   - the overview, feature claims, commands, compatibility notes, license terms and disclaimer quoted below.
2. **Public LPX `config.yml` gist**, linked directly from the archived page's `config.yml` spoiler:
   - gist: <https://gist.github.com/Ytnoos/2d138baa0eac22eaedd37ba44847c139>
   - pinned raw revision used for counting: <https://gist.githubusercontent.com/Ytnoos/2d138baa0eac22eaedd37ba44847c139/raw/c7fcfa73d1484c46b1226f7078f41015179f1e2c/config.yml>
   - gist page last update shown: **2026-09-24T18:13:12Z**;
   - 897 lines; **12 check families**, **50 check blocks**, **49 enabled**, **3 with `punish: false`**.

The public config is vendor-published documentation, not the plugin binary. Check labels such as `netty.a`, `flood.d` or `item.j` are opaque. The tables below report only what the public comments, option names and values indicate; they do not pretend to know undisclosed implementation details.

### 2.2 Aegis sources

- Repository: <https://github.com/YaroslavPetrushenko/AegisPacketShield>
- Runtime/version documentation: [README.md](README.md), [CHANGELOG.md](CHANGELOG.md), [SECURITY.md](SECURITY.md)
- Actual default configuration: [src/main/resources/config.yml](src/main/resources/config.yml)
- Benchmark guide and raw reports: [benchmarks/README.md](benchmarks/README.md)
- Final 2.31.0 evidence:
  - **148 unit tests** pass in `mvn clean verify`;
  - **46/46 item/NBT-guard checks**: 23/23 on Paper 1.21.1 native and 23/23 on Paper 1.21.1 forced onto PacketEvents 2.15.1. Each run verified legitimate creative-slot/window-click packets stayed connected, real oversized/depth/element/list/profile/components/nested-item payloads kicked with the expected `item-*` check, `/aps status`/`/aps violations` counters, `creative`/`all` policy reload behavior, clean shutdown and no Aegis plugin errors;
  - **G1 decoder corpus:** predecode-bytes and structural-NBT-depth waves on Paper 1.21.1 native and forced PacketEvents 2.15.1, with guard-on/guard-off baselines and an external-sampler event-loop latency probe; raw JSON/report in `benchmarks/results/2027-01-01-g1/`. This is host-specific self-test evidence, not an LPX head-to-head measurement;
  - **Carried evidence:** 22/22 per-family-policy checks from 2.30.0, 28/28 Bedrock-profile checks from 2.29.0, 24/24 builder-mode checks from 2.28.0, 32/32 command/tab checks from 2.27.0, 42/42 alert-journal checks from 2.26.0 and 24/24 VL checks from 2.25.0. Those exact runs were not repeated for this item-guard release;
  - **34 packet-rate families**, **23 payload settings** (22 numeric caps plus a blocked-custom-channel list), **15 operator command forms** in the help table, a public API, a read-only history/blocklist GUI, persistent blocklist/strike/alert files and a bounded content-free violation ring buffer.

These tests are self-authored and executed on test servers. They are useful engineering evidence, but they are not an independent security audit or third-party production benchmark.

---

## 3. Architecture, deployment and compatibility

| Dimension | LPX (public evidence) | AegisPacketShield 2.31.0 | Edge |
|---|---|---|---|
| Protection binding | Packet-level protection on Paper and related forks; “doesn't require any dependency”; does not use a fork to address NettyCrashers | Two runtimes: native Netty on Paper/Folia; PacketEvents compatibility on Spigot/Purpur/Bukkit and as fallback | Mixed |
| Server cores | Paper and related forks; Folia support advertised; known incompatibilities list ProtocolLib `<5.0.0`, Images/Denizen in some cases, Arclight and Java 8 | Paper/Folia native; Spigot/Purpur/Bukkit-based cores via PacketEvents 2.15.1+ | Mixed |
| Minecraft versions | Public claim: **1.8+** compatibility | **1.21.x and 26.x** only; tested Paper 1.21.1/1.21.4/1.21.8/1.21.11/26.1.2/26.2–26.4.1, Folia up to 26.3 available builds, Spigot/Purpur compatibility rows | **LPX** |
| Java | Java 17+ is required (Java 8 listed as incompatible) | Java 21 for 1.21.x, Java 25 for 26.x | **LPX** |
| Extra plugin on Paper/Folia | None | None in native mode; optional forced PacketEvents/fallback | Parity |
| Extra plugin on Spigot/Purpur/Bukkit | None per “Dependency Free” claim | PacketEvents 2.15.1+ required | **LPX** |
| Folia | Advertised | Native on tested Folia 1.21.11/26.1.2/26.2/26.3; no Folia 26.4 build was available for testing | Parity at feature level; Aegis publishes exact tested builds |
| Bedrock/Geyser | Public config has `options.geyser: false` switch | `packet-guard.bedrock-profile`: optional Floodgate API lookup by reflection, explicit name list, and a per-session frame/byte/packet-family multiplier (default 2x); payload/command/hard-size, pre-login and IP/global checks unchanged; `bedrockStatus()` and `/aps status` diagnostics; G4 delivered in 2.29.0 | **Aegis G4 delivered** — LPX keeps a direct plugin switch; Aegis adds explicit list, fail-closed detection and structured status (no real Geyser client live-tested) |
| AxiomPaper | Public config has `options.axiom: false` switch | No documented AxiomPaper switch | **LPX** |
| Proxy-aware client identity | Not described in the reviewed public overview/config; overview explicitly says it does not protect “Proxy level exploits” | Velocity modern/legacy and BungeeCord forwarded address resolution, trusted-proxy CIDR allowlist, forwarded IP used for blocklist/limits/alerts | **Aegis** |
| Packet-day-to-day network protection | LPX explicitly disclaims DDoS, bot and proxy-level exploits; it runs on Spigot instances | Has L7 connection admission, handshake/IP/session limits, adaptive anti-bot, attack mode/panic. Still **not** a volumetric L3/L4 DDoS appliance | **Aegis** on documented L7 protections; neither replaces upstream DDoS protection |
| License/offline operation | Boot-time license request to vendor license server; one-network license; request may take up to 24 hours; machines whitelisted via Discord bot | No license server, no activation wait; official builds may be used on Minecraft servers | **Aegis** |
| Source availability | Closed binary; TOS forbids redistribution, decompilation and reverse engineering | Source-available, **all rights reserved**; builds/source require permission for copying/modification/redistribution, but the code is published for inspection and tests/benchmarks are reproducible | **Aegis** on inspectability; neither is open source |
| Current public maturity signal | v3.7.7; page tabs show 166 updates, 153 reviews | 2.31.0; 148 unit tests; extensive self-published compatibility/live matrix; no public independent reviews or long-term production dataset in the repo | **LPX** |

Neither project is a substitute for host/network DDoS scrubbing or an anti-cheat. LPX's disclaimer also excludes redstone lag machines, dupes and illegal creative items; Aegis's README likewise calls itself not an anti-cheat and not a replacement for item/NBT auditing or permissions.

---

## 4. Feature-by-feature matrix

Verdict column means “edge on the public evidence reviewed here”, not a controlled test result.

| # | Capability | LPX public evidence | Aegis 2.31.0 | Edge |
|---:|---|---|---|---|
| 1 | Per-IP handshake/connection rate limit | Not described; page disclaims bot/DDoS/proxy protection | Per-IP handshake token bucket (`2/s`, burst `4` default) plus per-IP concurrent limit (`6`) | **Aegis** |
| 2 | Global handshake and concurrent connection limits | Not described | Global handshake bucket (`250/s`, burst `500`) and global cap (`2000`) | **Aegis** |
| 3 | IPv6 grouping | Not described | `/64` grouping configurable prefix length | **Aegis** |
| 4 | Persistent manual blocklist/whitelist | Not described in reviewed material | `blocked-ips.yml`, `/aps banip`, `/aps unbanip`, `/aps listips`, whitelist, reason/duration/automatic flag | **Aegis** |
| 5 | Automatic IP blocks and bounded state | Not described | Automatic IP block after threshold, separate auto-entry cap that never evicts manual blocks | **Aegis** |
| 6 | Escalating repeat-offense blocks | Not described | Strike memory, multiplier, maximum duration, persistent `block-strikes.yml`, cap/eviction, immediate flush for manual/API changes | **Aegis** |
| 7 | Adaptive budgets under global pressure | Public VL/limiter material is per-check config; no global adaptive scale described | Pressure-based 5% step tightening to a floor, linear recovery, per-session rate reconfiguration | **Aegis** |
| 8 | Attack mode / manual panic | Not described | Overload-triggered attack mode and manual `/aps panic`; allowlist/whitelist behavior documented | **Aegis** |
| 9 | Proxy-forwarded real IP | Not described; proxy-level exploits disclaimed | Velocity/BungeeCord forwarding, trusted-proxy CIDRs, forwarded IP used consistently across blocklist/limits/alerts | **Aegis** |
| 10 | Pre-zlib/decompression-bomb guard | Public config has flood/Netty caps, but no explicit pre-zlib guard is documented in reviewed material | Compressed and declared-decompressed caps checked before zlib; malformed compression header rejection; tested live on Paper, Folia, Purpur, Spigot | **Aegis** on explicit public spec/evidence; do not assume LPX lacks internal equivalents |
| 11 | Frame/decompressed size limits | LPX has Netty/flood checks and configurable thresholds; exact pre-zlib placement not public | Decompressed frame cap (`512 KiB` default, `2 MiB` hard cap), compressed cap, server-wide and per-session byte budgets | **Mixed** — Aegis publishes the explicit model |
| 12 | Per-session/server-wide frame, byte and total-packet budgets | Cross-check equivalents not all identifiable from opaque LPX labels | Frame rate, byte rate, total-packet rate plus server-wide frame budget, all with pressure scaling | **Aegis** |
| 13 | Per-family packet rate limits | Public `flood.b` has per-packet-type limits for 15 packet types, with byte bands, periods, warnings and flag/drop action | `34` named families, token-bucket rate/burst, global total packet budget, adaptive scaling | **Mixed** — Aegis has more named families and adaptive/global budgets; LPX has richer per-row condition/action controls |
| 14 | Lag-burst-safe rate VL | Page claims “accurate way to count spam packets” and a “fully working VL system to prevent false flags when players lag”; algorithm not public | Independent per-family VL; at most one weighted award per `episode-seconds` (default 1 s) regardless of burst size; min floor, per-family decay and max-vl; unit/live tested | **Aegis** on disclosed algorithm and evidence; LPX claim unverified |
| 15 | Per-check `min-vl`, `max-vl`, buffer/decay, `enabled`, `punish` | Explicit in public config for every check block; 50 blocks, 49 enabled, 3 `punish: false` | Per-family VL policies over 34 rate families + `total`/`frame-rate`/`frame-bytes`: `enabled`, drop/kick action, weight, min/max VL, episode/decay, punish command; G2 delivered in 2.30.0. No per-check multiplicative buffers or byte-band conditions (G7 remains) | **Near-parity/Mixed** — Aegis covers the per-family policy surface; LPX has more check types and buffer/byte-band tuning |
| 16 | Configurable punishment commands per check | Public config has `punish-commands` per check, default `lpx kick %player% ...` | Optional per-family `punish-command` runs as console after a policy kick with single-pass `%player%`/`%check%` only; no `%detail%`/player text; G2 delivered in 2.30.0 | **Near-parity** — LPX exposes this across every check type; Aegis restricts to rate-family kicks with safer placeholders |
| 17 | Kick on packet-handler exception | Public config option `kick-on-exception: true`; Netty watchdog/dump options exist | Startup fails closed for invalid config/missing PacketEvents. Some compatibility payload-wrapper failures fail open with a rate-limited warning while rate/size checks remain active; no general per-exception kick policy | **LPX** on policy granularity; different fail-closed design at startup |
| 18 | Optional silent failure | Public config `silent-failures: false`; enabling allows login during injection failures | No silent-failure mode; startup is fail-closed | **Different trade-off**; Aegis is stricter at startup, LPX gives operators a choice |
| 19 | Netty item-decode suppression and pre-decode policy | Public config `disable-item-decoding`: `CREATIVE`, `ALL` (default), `SMART`, `NONE`; creative exemptions for `custom_name`, `lore`, `enchantments` | `packet-guard.item-guard.item-decoding-policy`: `structural` (default, raw cap + post-decode checks, no stripping), `creative` (deny creative-slot before decode) and `all` (deny creative-slot + container-click before decode). Pre-decode raw cap `max-item-packet-bytes` and policy; opt-in deny modes can ghost. G1 delivered in 2.31.0 | **Near-parity/Mixed** — Aegis has explicit pre-decode cap/policy with documented ghosting; LPX has per-component creative exemptions and undisclosed suppression internals |
| 20 | Item/NBT structural depth and count caps | Public `netty.b`: `max-item-depth: 4`, `max-items-per-packet: 1458`, `max-nbt-elements-per-packet: 1800`, `max-nbt-depth: 64` | Recursive native/PacketEvents item/component/NBT guard: item depth 4, items per packet 1458, components per item 128, NBT depth 64, NBT elements 1800, list/array entries 256, profile properties 16/bytes 8192; strict config validation; G1 delivered in 2.31.0 | **Near-parity/Aegis on disclosed evidence** — same public depth/count dimensions plus tests and corpus; LPX item-content heuristics remain |
| 21 | Window/container state inspection | Public `window.a–e`, including hashed slot changes (`90`) and components per stack (`128`), buffers and version-change logic | Container click/button/creative slot/recipe-book rates, `container-click-slots: 64`, and item/nested-stack structural budgets from G1; no hashed component-state or stacking heuristic documented | **LPX** (G8 remains) |
| 22 | Creative packet checks | Public `creative.a–i`: numeric ranges, blacklisted strings (`run_command`, `translation.test.invalid`), max values and other limits | `creative-slot` rate/payload caps, G1 raw cap/policy and recursive item/NBT budgets; no equivalent set of creative string/index blacklists | **LPX** (G8 remains) |
| 23 | Item anomaly checks | Public `item.a–k`: text/ASCII, bytes/resize, translate/keybind, list/array, container-item count, profile properties/bytes, charged projectiles, tool rules, can-break predicates/properties, book limits, etc. One check disabled by default | Book pages/chars/total/title, rename/sign/command caps, blocked custom channels, and G1 structural list/array/profile/component/nested-item budgets; no equivalent item-content anomaly family set | **LPX** (G8 remains) |
| 24 | Placement checks | Public `place.a–c`: max thresholds (`100`, `70`, `50`), `teleport-grace`, buffers | No dedicated placement-burst check family in the default 34 families; recipe placement, use/interact rates and general frame/packet budgets exist | **LPX** |
| 25 | Position/movement checks | Public `position.a–d`: delay/hard/ignore-fly options and numeric maxima | `movement` rate/burst and adaptive scaling; no position-range/delay/fly-specific checks in the reviewed config | **LPX** |
| 26 | Flood conditions by packet type and byte size | Public `flood.b`: per-type `max`, `interval`, `periods`, `warnings`, `action: flag/drop`, `min-bytes`, `max-bytes`, `allow-duplicates`; `flood.c/d/f/g` include size/sustained/low-slot behavior | Token buckets with rate/burst; total/frame/byte budgets; payload field caps; no disclosed per-type period/warning/byte-band rule set | **LPX** on rule expressiveness; **Aegis** on adaptive/global layer |
| 27 | Payload validation breadth | Public families include payload, book, tab, command, recipe; individual payload check semantics mostly opaque | Explicit caps for chat, commands, suggestions, rename, signs, command blocks, structure, jigsaw, recipe IDs, cookies, books, container clicks, custom payloads, client brand and blocked channels | **Mixed** — Aegis's field list is explicit; LPX has additional string/pattern checks |
| 28 | Dangerous-command denylist | Public `command.a` blocks WorldEdit `//calc`/`//eval`, HolographicDisplays `readtext`, PEX promote/demote, Multiverse `^`/`<`, `/execute`, etc.; editable list | `packet-guard.command-rules.blocked-command-prefixes`: editable anchored prefixes, case/whitespace/leading-slash normalized, checked after length limits, with packet-guard bypass and content-free rule-only details. G6 delivered in 2.27.0; defaults are more conservative (no `/execute`, `/promote`/`/demote`) | **Near-parity/Mixed** — both offer editable anchored lists; LPX ships broader defaults, Aegis exposes explicit safe defaults and bypass/detail controls |
| 29 | Suspicious tab-completion patterns | Public `tab.a/b`: starts/contains patterns and character list; `tab.b` has `punish: false` | `blocked-tab-prefixes` + `blocked-tab-substrings`: editable literal case-insensitive tab patterns with trailing-space significance, bypass and rule-only detail. G6 delivered in 2.27.0; no character-list rule, and the broad `*.` pattern is not a default | **Near-parity/Mixed** — Aegis has prefix/substring rules; LPX additionally exposes character-list matching and broader by-default patterns |
| 30 | Recipe/cookie checks | Public recipe `a/b`; no further options shown in public config | Recipe ID length (`128`), recipe-book/place-recipe rates, cookie key/payload limits | **Both cover the category; details not comparable** |
| 31 | Book checks | Public `book.a` with max `15` | Book pages `30`, page chars `1024`, total chars `18,000`, title `32`, edit-book/rate limits | **Both; thresholds differ and are configurable** |
| 32 | Gameplay mechanics | Public options: nether-portal delay, max arrow velocity, shears cooldown, break-close-inventory, trapdoor/rail redstone, container-interact delay | No gameplay-mechanic cooldown module; focuses on connection/frame/packet/payload checks | **LPX** (scope difference) |
| 33 | Printer/Schematica compatibility | Advertises automatic printer-mode detection, `place-threshold`, `disable-delay`, printer alerts/permission and a Printer API; says this avoids false kicks | `packet-guard.builder-mode`: manual `aegisps.builder` permission or auto-detection after 10 `block_place`/use-item packets in 2 s, 30 s idle window, use-item bucket ×4, `builder` alert and `builderStatus()` API; G3 delivered in 2.28.0. No dedicated Printer API or place-specific geometry checks | **Near-parity** — Aegis addresses false kicks with a bounded, tested builder mode; LPX retains Printer API and broader place checks |
| 34 | Item stripping sent to client | Public `item-strip` (BETA): optional removal of components/NBT from `WINDOW_ITEMS`, optional `SET_SLOT`, default `container`/`BlockEntityTag` lists | No outbound item-strip feature | **LPX** |
| 35 | Discord-compatible webhook alerts | Public `discord` section: `enabled`, `url`, `color`, templated `content` with player/check/type/VL/infos/description | Optional `alerts.webhook-url` mirrors generated alerts as Discord JSON with `allowed_mentions.parse: []`; one daemon worker, 64-entry queue, 3 attempts/backoff, secret URL never logged | **Mixed** — LPX has free-form color/template fields; Aegis documents queue/retry/secret-safety controls (G5 delivered in 2.26.0) |
| 36 | Alert history/retention | Public `alerts.store: true`, `alerts.days: 14`; GUI/files for recent alerts | `alerts-history.log` persists generated alert text for 14 days / 5000 entries by default with age/batch-cap pruning and `/aps alerts history [page]`; the in-memory 256-entry violation ring remains separate | **Mixed/Parity** — G5 closed in 2.26.0; LPX advertises per-check hover/GUI, Aegis adds bounded retention and an operator command |
| 37 | Packet logger | Public: heavy-packet threshold (`5 ms`), listed-packet threshold (`50 ms`), ignored packets, console/file/both output, player and packet whitelist/blacklist; disabled by default but configurable | `/aps debug <player> [seconds]`: content-free metadata only for one player, 5000-packet activation cap, bounded writer; no heavy-latency threshold, per-packet allow/deny list, console/file output choice | **LPX** on forensic depth; **Aegis** on strict privacy/content-free bounds |
| 38 | Netty watchdog/thread dump | Public debug option with `max-time`, `check-frequency`, `report-cooldown`; vendor warns not for production | No equivalent thread-health watchdog/dump | **LPX** on debug capability |
| 39 | Alert formatting and staff controls | Per-check hover with description/infos and VL/max; `/lpx alerts`; printer alert permission; alerts-on-join; alert store | Staff permission, `/aps alerts` persistence, per-category cooldown/suppression, `/aps violations` pagination and a `builder` alert category; no hover per-check descriptions or per-player printer alert toggle | **Mixed** |
| 40 | GUI | `/lpx gui` for recent alerts/files | `/aps gui` recent violations and blocked IPs, read-only; paginated commands for violations/listips/strikes | **Mixed** — Aegis has useful read-only operator views; LPX advertises a fuller alert-history GUI |
| 41 | Operator commands | `/lpx alerts`, `reload`, `gui`, `clear`, `kick <player> <message>` | `/aps help`, `status`, `gui`, `reload`, `alerts`, `alerts history`, `banip`, `unbanip`, `listips`, `strikes`, `strikes clear`, `why`, `violations`, `debug`, `panic` | **Aegis** |
| 42 | Per-IP diagnostics | Not described | `/aps why <ip>` plus `/aps strikes`, `/aps violations`, `/aps listips` | **Aegis** |
| 43 | Public developer API | Public page documents a Printer API and says there is an API option; no broader metrics/strike API is described in the reviewed material | `AegisPacketShieldApi`: live counters, recent violations, blocklist, composition/strike/builder status, block/unblock and clear-strike methods; async/Folia-safe | **Aegis** on documented breadth; LPX's printer API is more specialized |
| 44 | Hidden command / coarse permissions | Public `hidden-command`, `bypass-permission`, `alerts-on-join`, `silent-failures` | `aegisps.bypass` / `bypass-players` (packet guard only); no hidden-command mode in reviewed config | **LPX** on cosmetic/stealth options; Aegis has richer granular permissions |
| 45 | Update notification / telemetry | Public `check-updates`, optional bStats | No built-in update checker or bStats | **LPX** on convenience; **Aegis** on privacy/no third-party telemetry |
| 46 | External config / fallback option | Public `external-config` and `force-fallback` | Config fixed in data folder; `runtime-mode` and native fallback are configurable | **Mixed / low impact** |
| 47 | Fail-closed invalid config | Not stated; LPX has config update and reload | Invalid value rejected with exact YAML path; startup fails closed; reload keeps old settings | **Aegis** |
| 48 | Reproducible tests/public benchmark | Public page does not publish a unit-test count or reproducible benchmark protocol; buyer reviews claim low overhead | 148 unit tests, published live-check matrices, G1 decoder corpus/latency report, benchmark harness accepting only a legally licensed LPX jar for comparison | **Aegis** on evidence transparency; no independent validation |
| 49 | Long-term market evidence | 166 updates and 153 reviews shown on archived page; buyer reviews describe scalability and support | New project; no comparable public review/history corpus in this repository | **LPX** |
| 50 | Documentation of limitations | Public disclaimer covers DDoS/bot/proxy, vanilla mechanics, redstone/dupes/illegal creative | Extensive honest-limitations section, test matrices, code/config/API docs | **Aegis** on public limitation detail; both have material exclusions |

---

## 5. The rate limiter and VL: what is actually comparable

### 5.1 What LPX publicly says

The archived overview states:

> “Smooth Packet Limiter … LPX has an accurate way to count spam packets and has a fully working VL system to prevent false flags when players lag.”

It also describes automatic printer/Schematica detection as a way to guarantee no false kicks for those users, and says the configuration lets an operator enable/disable kicks for every check, disable checks and change values.

The public config shows concrete policy controls that Aegis does not currently expose:

- per-check `enabled`, `punish`, `min-vl`, `max-vl`, `punish-commands`;
- per-check buffer settings such as `max`, `multiply`, `decay`;
- a global `clear-task` with `delay: 300` (reset task enabled by default);
- different `max-vl` values per check and per check family;
- `action: flag` or `drop` inside `flood.b` per-packet limits;
- optional byte-band conditions and duplicate allowance.

What the public material **does not** establish:

- how LPX counts an episode or weights different packet families;
- whether its VL is per session, per check, per player or some combination in each code path;
- its exact false-positive rate on a single-tick lag burst;
- whether the claims were measured against a particular lag model.

### 5.2 What Aegis does

The rate path is documented in `README.md` and implemented by `RateViolationState` with per-family `RateViolationLevel` entries:

- Excess total-packet, per-family packet, frame-rate and byte-rate events **drop only the offending packet/frame** unless a family selects `action: kick`.
- Each family has an independent VL. To the extent the policy is enabled, it awards at most one weighted increase per `episode-seconds` (default 1 s) with a `min-vl` floor, regardless of how many packets that episode drops.
- Per-family overrides can set `enabled`, `action` (`drop`/`kick`), `weight`, `min-vl`, `max-vl`, `episode-seconds`, `decay-seconds` and an optional console `punish-command` with `%player%`/`%check%` placeholders; defaults inherit global `kick-at`, episode and decay.
- One point decays per `decay-seconds` (default 30 s); the family kicks when its level reaches `max-vl` (default 5).
- Payload, command, oversize-frame and malformed pre-zlib violations bypass VL and kick immediately.
- `violation-level.enabled: false` restores immediate rate kicks for enabled policies.
- The dropped packets are the protection; the kick threshold is explicitly described as session hygiene, not a safety requirement.

The 2.25.0 fix was motivated by a concrete flaw in 2.24.0: charging one VL per dropped packet meant a lag burst with five dropped packets reached `kick-at` immediately. That is the opposite of the false-positive protection VL is meant to provide.

### 5.3 Assessment

**Where Aegis is stronger on public evidence:**

- It states the anti-lag-burst policy precisely and tests it at unit and live levels. The 2.25.0 scenario demonstrates that dropping 8 packets in one burst produces one VL, not eight.
- It explicitly separates “drop” (protection) from “kick” (hygiene), matching the operator's reasoning about an attacker held below the kick threshold.
- It extends VL to frame-rate and byte-rate events through the same shared episode gate in both runtimes.

**Where LPX is stronger on public evidence:**

- Aegis now exposes independent per-family levels with weight, floor/ceiling, timing and punish overrides for all 34 rate families plus total/frame checks; a single-family lag burst remains one episode. The weight/floor controls give operators deterministic tuning without waiting on a background clear task.
- LPX still spans more check families (including item/NBT, window, creative, position, command and tab heuristics), and its public buffer/byte-band rules remain richer than Aegis's per-family knobs (G7/G8 remain open).
- LPX's printer/Schematica compatibility remains broader through its dedicated Printer API and place-specific checks. Aegis 2.28.0 adds a bounded builder mode (manual permission or placement-burst auto-detection) that multiplies only the per-session use-item bucket, alerts on activation and exposes `builderStatus()`.
- LPX's larger public update history and review base are evidence of market usage; Aegis's self-tests cannot replace independent field data.

**Bottom line:** Aegis's lag-burst accounting is the better-specified and better-tested mechanism in the reviewed public evidence. LPX still offers more knobs for tuning false positives per check and for specialized client modes. A head-to-head false-positive study on the same lag traces, packet captures and server policies is still required before claiming superiority for VL overall.

---

## 6. Deep inspection and the NettyCrasher gap

LPX's strongest publicly described security differentiator is not the rate limiter alone:

> “Avoid NettyCrashers, prevents netty threads to be blocked by exploits without using any fork.”

> “UNIQUE FIX FOR NETTY CRASHERS … A NettyCrasher makes Netty's threads busy when a packet gets decoded, so the server can't handle future packets for a bit, not allowing new players to join and timeouting a few online players.”

The public config shows how seriously this is treated:

- `disable-item-decoding: SMART` by default, with `CREATIVE`, `ALL` and `NONE` modes and creative exemptions;
- recursive item and NBT budgets in `netty.b` (`max-item-depth: 4`, `max-items-per-packet: 1458`, `max-nbt-elements-per-packet: 1800`, `max-nbt-depth: 64`);
- dedicated window, item, creative and place families with hashed component state, slot counts, ASCII/text restrictions, profile/container/tool-rule limits, etc.;
- a per-check `kick-on-exception: true` policy and optional Netty watchdog for debugging blocked threads;
- `flood` checks for per-packet byte bands, sustained rates and low-slot behavior.

**Aegis 2.31.0 closes the structural G1 decode-protection gap.** It now has:

- compressed, declared-decompressed and actual-decompressed frame caps plus pre-zlib header validation;
- `packet-guard.item-guard`: a pre-decode raw item-packet cap (`max-item-packet-bytes`, default 65536) and explicit `structural`/`creative`/`all` decode policy placed after decompression and before native packet decode (native runtime) or before Aegis item-wrapper construction (PacketEvents runtime);
- recursive post-decode item budgets: item depth 4, items per packet 1458, components per item 128, NBT depth 64, NBT elements per packet 1800, list/array entries 256, profile properties 16 and profile bytes 8192, with fail-closed malformed/cyclic handling;
- strict configuration validation, `item-*` check names in `/aps violations`, `Item guard:` status, `itemViolations`/`itemDecodeDenials` metrics and a documented default (`structural`) that does not strip/ghost items;
- a reproducible two-wave G1 item/NBT decoder corpus (predecode byte cap and structural NBT depth) with guard-on/guard-off baselines and an external-sampler event-loop latency probe on Paper 1.21.1 native and forced PacketEvents 2.15.1.

**What remains different or unproven:**

1. LPX's exact `SMART`/`CREATIVE`/`ALL` suppression semantics and creative component exemptions are not disclosed; Aegis's equivalent is a transparent raw cap plus `structural`/`creative`/`all` hard-deny policy with documented ghosting trade-offs, not a proven behavioral clone.
2. Window hashed-slot/component heuristics, creative string/index blacklists and item-content anomaly families (G8) remain LPX-only in the public evidence; Aegis's G1 budgets are structural, not a content allowlist.
3. LPX's per-check exception/watchdog controls and byte-band flood rules remain more granular (G7/G10).
4. No licensed LPX jar was available, so the G1 latency corpus compares Aegis guard-on vs guard-off on this host; it is not a head-to-head LPX benchmark.

The remaining public-feature gaps are now P1/P2 (G7–G17), not a missing P0 decode guard. Aegis should not claim universal NettyCrasher parity or superiority over LPX without a licensed head-to-head run; it can claim that its own G1 raw cap/policy and recursive budgets are implemented, tested live in both runtimes, and verified by the committed corpus and latency report.

---

## 7. LPX's public check inventory (12 families, 50 blocks)

Counts below are from the pinned public gist revision. They describe the **published default config**, not hidden code. Check letters are vendor labels.

| Family | Blocks (enabled) | Public options/constants | Apparent coverage | Aegis 2.31.0 comparison |
|---|---:|---|---|---|
| `netty` | 2 (2) | `automatic: true`, `max: 98304`; per-version max comments; `max-item-depth: 4`, `max-items-per-packet: 1458`, `max-nbt-elements-per-packet: 1800`, `max-nbt-depth: 64` | Netty decode/item/NBT crash classes | **Both cover core crash classes**; Aegis 2.31.0 adds pre-decode raw cap/policy and recursive NBT/item budgets (G1); LPX exact decode behavior remains undisclosed |
| `window` | 5 (5) | Buffers (`max: 3`, `multiply: 0.25`, `decay: 1`); `cancel-on-new-versions`; `new-version-max-vl: 8`; `max-hashed-slot-changes: 90`; `max-hashed-components-per-stack: 128` | Window/container interaction state | **LPX deeper**; Aegis has container click/button rates and a click-slot cap |
| `item` | 9 (8) | `max: 50`/`max-modern: 100`; `remove-ascii`; `max-bytes: 255`, `resolved-tolerance: 3`, `resize`; translate/with/extra/`{` occurrence limits; `max-translate`, `max-keybind`; `max-list`/`max-array: 12`; container items `96`, nested items `256`, profile properties `16`/bytes `8192`, projectiles `16`, tool rules `96`, can-break predicates `192`/properties `256`, book pages `100`/page bytes `3072` | Item/NBT/component anomalies and limits | **LPX deeper on item-content heuristics**; Aegis 2.31.0 covers structural item/NBT budgets (G1), not the broader anomaly suite (G8) |
| `creative` | 9 (9) | Numeric limits `127`, `3000`, `16384`, `64`; blacklist `run_command`, `translation.test.invalid`; min/max `0…127` | Creative-mode packet manipulation | **LPX deeper**; Aegis has a creative-slot rate but no string/index blacklist |
| `place` | 3 (3) | Max `100` with `teleport-grace: 100`; max `70`; max `50`; buffers on two checks | Block placement bursts/positions | **LPX**; Aegis has no dedicated place family in the default list |
| `flood` | 6 (6) | `max: 1100`; per-type limits for 15 packet types with `max`, `interval`, `periods`, `warnings`, `action: flag/drop`, optional `min-bytes`, `max-bytes`, `allow-duplicates`; sustained/big/low-slot options | Packet flood shaping and byte-band rules | **Mixed**: LPX has more condition/action controls; Aegis has token buckets, global budgets, adaptive scaling and a broader family list |
| `position` | 4 (4) | `delay: 2000`, `hard: false`, `ignore-fly: true`; max `300000`; max `1000000` | Position/movement anomalies | **LPX**; Aegis has movement rate/burst and adaptive scaling |
| `payload` | 6 (6) | `delay: 1000`, `max: 15`; other checks have no extra options in the public file | Custom/plugin payload traffic | **Both cover the category**; exact checks are opaque |
| `book` | 1 (1) | `max: 15` | Book-related payload limits | **Both**; Aegis publishes separate page/total/title/rate limits |
| `tab` | 2 (2) | `starts` list (`/to `, `//to`, `/calc `, `//calc`), `contains` list (`targetoffset`, `for(`, `^(` , `*.`); `max-length: 256`; characters `[ ] { } @ = nbt`; second check has `punish: false` | Suspicious tab-completion/command content | **Near-parity** — Aegis 2.27 has editable tab prefixes/substrings plus length/rate; LPX additionally has a character list and broader defaults |
| `command` | 1 (1) | Editable dangerous-command list (WorldEdit calc/eval, HolographicDisplays readtext, PEX promote/demote, Multiverse `^`/`<`, `/execute`, `/$`, etc.) | Denylist of dangerous commands | **Near-parity** — Aegis 2.27 has editable anchored command prefixes plus length/rate; defaults deliberately omit `/execute`, `/promote`/`/demote` |
| `recipe` | 2 (2) | No additional public options | Recipe-related packets | **Both**; Aegis has recipe ID and recipe-book/place rates |

Additional public `options` outside the 50 checks include:

- `kick-on-exception`, `silent-failures`, `alerts-on-join`, `hidden-command`, `bypass-permission`;
- `disable-item-decoding`, `creative-exempts`, `dialog-payload-max-bytes: 32768`, `dialog-payload-bytes-per-second: 262144`;
- `geyser`, `axiom`, `check-updates`, `bstats`;
- `clear-task` (enabled, delay 300), `printer.*`, `mechanics.*`;
- `alerts.store`, `alerts.days: 14`, `punish-delay`, `debug`, `log-cancelled-packets`;
- `item-strip.*`, `external-config`, `discord.*`, `packet-logger.*`.

Aegis's `dialog`/UI payload handling should be assessed separately when 26.x dialog packet support is expanded; the absence of a public dialog-specific setting in Aegis is a possible parity item, not proof that no generic custom-payload cap covers it.

---

## 8. Operations, forensics and evidence

### 8.1 Alerts and operator visibility

**LPX** publicly documents:

- a GUI and files for recent alerts;
- per-check alerts formatted with check type, VL/max-VL and hover details;
- alerts stored for 14 days in the public default config;
- free-form Discord webhook content with player/check/VL/infos/description;
- per-player alert opt-in/out, printer alerts and a punish delay;
- `/lpx alerts`, `/lpx gui`, `/lpx clear`, `/lpx reload`, `/lpx kick <player> <message>`.

**Aegis 2.31.0** has:

- permission-based staff alerts with `/aps alerts` persistence;
- per-category cooldown and “suppressed: N” folding;
- a persisted `alerts-history.log` with 14-day/5000-entry defaults, age/batch-cap pruning and `/aps alerts history [page]` (8 per page, newest first);
- optional Discord-compatible `alerts.webhook-url` delivery through one daemon worker, a 64-entry queue, up to three attempts with backoff, `allowed_mentions.parse: []`, no URL logging and bounded content;
- `/aps violations [page]` over a separate bounded in-memory ring (256 entries, 8 per page) and `/aps gui`;
- `/aps why <ip>` diagnostics, `/aps strikes`, `/aps listips`, `/aps status` with adaptive/blocklist counters;
- a much broader API, but no built-in `/aps kick`.

**Assessment:** Aegis now matches the documented durable-history and webhook surface of LPX (G5, closed in 2.26.0) while adding bounded queues, explicit retry limits and secret-safe logging. Aegis still has the stronger diagnostic command set and API. LPX still has the richer per-check alert context (hover descriptions/infos and `%vl%/%max-vl%`) and free-form webhook color/content templates; Aegis mirrors the generated alert text as plain content and keeps `alerts-history.log` distinct from its 256-entry in-memory violation ring. Worked alerts are verified before and after restart on Paper 1.21.1 in both runtimes; an actual Discord delivery was not used in that test (a local loopback webhook was).

### 8.2 Packet logger

LPX's public logger supports:

- heavy-packet logging after a configurable processing threshold (5 ms default);
- a separate threshold for listed movement/tick packets (50 ms);
- ignored packet types;
- `CONSOLE`, `FILE` or `BOTH` output;
- whitelist/blacklist modes for players and packets;
- an optional Netty watchdog that dumps blocked threads;
- `/lpx clear` to clear old packet logs.

Aegis `/aps debug <player> [seconds]`:

- logs only metadata: time, username, IP guard key, packet class/type and sizes;
- never records chat, command or book text;
- caps each activation at 5,000 packets;
- uses a bounded writer so disk stalls do not block Netty;
- does not expose heavy-packet latency thresholds, per-packet filters, console output or a thread watchdog.

**Assessment:** For incident forensics, LPX is more capable. For privacy and bounded resource use, Aegis's logger is deliberately safer. The right closure is an opt-in, content-free forensic mode with expiry, redaction, size bounds and local-only defaults — not an unrestricted copy of full packet logging.

### 8.3 Tests and benchmarks

Aegis's public repository provides:

- 148 unit tests covering token buckets, per-family VL state/policies and punish expansion, recursive item/NBT/component budgets and malformed/cyclic graphs, native authlib record accessors and Paper 26 component-template shapes, strict item-guard validation, command/tab rule normalization and matching, builder-mode window/threshold/idle/refresh and budget tests, Bedrock-profile config normalization/ranges and `BedrockStatus` validation, grouping, proxy/CIDR resolution, payload validators, pre-zlib guard, bounded violation history, alert-history persistence/retention/caps/escapes, webhook JSON/retry/secret-safe logging, adaptive blocks, strike persistence/caps and config validation;
- published live matrices on multiple Paper/Folia versions and compatibility cores;
- a reproducible benchmark harness and raw reports; it accepts a licensed LPX jar via `--lpx-jar` but does not bundle one.

LPX's reviewed public page provides buyer reviews and update history, but no comparable unit-test count, captured-corpus report or benchmark protocol. Buyer reviews such as “performance overhead is negligible” are opinions without a published workload or hardware baseline.

**Assessment:** Aegis has better evidence transparency. It does not yet have LPX's years of third-party production exposure, and its benchmark reports have no LPX column. A licensed LPX jar is still required for a legitimate head-to-head benchmark.

---

## 9. Commercial, licensing and risk differences

- **Price and license:** LPX's archived page shows **$19.97**, a one-network license, boot-time license requests and a possible 24-hour request wait. Aegis's official builds may be used on Minecraft servers at no charge; there is no license server or activation wait.
- **Source and restrictions:** LPX's public terms prohibit redistribution, decompilation and reverse engineering. Aegis's `LICENSE` makes the source public for viewing only and reserves all rights; prior releases remain MIT. Aegis is not open source and its source/build copying rules must be respected.
- **Support:** LPX publicly offers Discord-based license/support contact and has a large review history. Aegis has GitHub issues and reproducible docs but no comparable commercial support contract.
- **Telemetry:** LPX publicly exposes bStats and update-check switches. Aegis has no bStats or automatic update check; this is a privacy/no-telemetry advantage and a convenience gap.
- **Operational lock-in:** LPX's boot license check creates a dependency on the vendor's license server and a network-specific license. Aegis has no such dependency, but an operator must subscribe to release notifications themselves.

These are product and risk differences, not proof that either is more secure.

---

## 10. Gap-closure plan

The following plan closes LPX's documented lead without copying its code or defaulting to unsafe behavior. Priorities reflect value to server operators and risk of false positives/regressions, not a promise of a specific release date.

**Status after 2.31.0:** G1, G2, G3, G4, G5 and G6 are delivered and verified; no open P0 gap remains. The remaining parity and evidence work is P1/P2 (G7–G17).

### P0 — closed (no open P0 gap)

| ID | Gap | Deliverable | Acceptance criteria |
|---|---|---|---|
| **G1** | **Done in 2.31.0:** Netty/item/NBT structural checks and optional decode suppression | Delivered: pre-decode raw cap and `structural`/`creative`/`all` policy on both runtimes; recursive item depth/count, component count, NBT depth/elements, list/array and profile budgets with strict validation; Paper 26 component-map/template and authlib shapes; `item-*` checks and metrics | 18 new unit tests (148 total), 46/46 live checks on Paper 1.21.1 native + forced PacketEvents, and G1 decoder corpus/latency report with guard-on/off baselines; default structural mode does not strip/ghost; 26.x/Purpur not live-rerun |
| **G2** | **Done in 2.30.0:** Per-check/per-family policy | Delivered: independent per-family VL state for 34 rate families + total/frame-rate/frame-bytes, overrides for enabled, drop/kick action, weight, min/max VL, episode/decay and optional console punish command with safe placeholders | 10 new unit tests (130 total) and 22/22 live checks on Paper 1.21.1 native + forced PacketEvents verify weighted episode gating, max-vl kick, punish command, status/violation history, clean shutdown and no errors |
| **G3** | **Done in 2.28.0:** Printer/Schematica compatibility | Delivered: manual `aegisps.builder` permission or auto-detection after 10 placements in 2 s, 30 s idle window; only the per-session use-item bucket is multiplied (default 4x, capped 20x); total/frame/byte/payload/command limits stay active; `builder` alert and `builderStatus()` API | 8 new unit tests (115 total) and 24/24 live checks on Paper 1.21.1 native + forced PacketEvents verify relaxed burst with zero violations, bounded overflow, activation alert, idle expiry, status/API data and clean shutdown |
| **G4** | **Done in 2.29.0:** Geyser/Bedrock profile | Delivered: optional Floodgate API lookup by reflection, explicit `players` list, per-session frame/byte/packet-family multiplier (default 2x, range 1–5), builder bucket included, `BedrockStatus` API and `/aps status` diagnostics; payload/command/hard-size, pre-login and IP/global controls unchanged | 5 new unit tests (120 total) and 28/28 live checks on Paper 1.21.1 native + forced PacketEvents verify the explicit-list path, scaled vs normal bursts, bounded overflow, active-session counts, Floodgate unavailable fallback, clean shutdown and no errors; the real Geyser/Floodgate client test was not available |
| **G5** | **Done in 2.26.0:** Persistent alert history and Discord-compatible webhook | Delivered: bounded `alerts-history.log` (14 days / 5000 entries default), `/aps alerts history [page]`, optional webhook with one daemon worker, 64-entry queue, three limited attempts/backoff, and disable switches | 12 new unit tests (99 total) and 42/42 live checks on Paper 1.21.1 native + forced PacketEvents verify history/command before and after restart, webhook JSON/header/one delivery/no resend, secret absent from logs, and clean shutdown; best-effort delivery and retention limits are documented |
| **G6** | **Done in 2.27.0:** Suspicious command and tab-completion rules | Delivered: editable anchored command prefixes, literal tab prefixes/substrings, normalization, packet-guard bypass, content-free rule-only details, validated defaults and clear config errors | 8 new unit tests (107 total) and 32/32 live checks on Paper 1.21.1 native + forced PacketEvents cover real tab and command kicks, allowed-command and bypass survival, `/aps violations`/status counters, persisted rule alerts without command text, clean shutdown, and blank-rule rejection |

### P1 — important parity and safety work

| ID | Gap | Deliverable | Acceptance criteria |
|---|---|---|---|
| **G7** | Fine-grained flood conditions | Optional per-family byte-band/period/warning conditions and action choice, in addition to token buckets and global budgets | Unit tests for all condition boundaries; live tests show identical packet counts and decisions; adaptive scaling remains correct; no regression in lag-burst episode accounting |
| **G8** | Window/item/creative anomaly checks | Add targeted checks for hashed slot/component changes, creative string/index blacklists, creative/item profiles, and configurable limits from public categories; keep checks individually toggleable | Each check has valid/invalid live samples, per-check metrics, and false-positive controls; docs clearly distinguish these from generic payload caps |
| **G9** | Forensic packet logging mode | Opt-in heavy-latency logging for selected players/packets, thresholds, console/file/both output, bounded rotation, redaction and explicit warnings; optional thread-health snapshots in debug mode only | Default remains off; logging cannot block Netty or grow without bound; sensitive content remains redacted; operator can clear capped logs; tests for thresholds/filters/shutdown |
| **G10** | Exception policy and watchdog | Configurable handler-exception alert/kick behavior, exception counters and optional debug thread dump; fail-closed startup stays intact | Unit/live fault injection verifies selected policy; metrics and alerts appear; default remains conservative; no exception storm can kick unrelated players or freeze the server |
| **G11** | Placement/position bounds | Optional block-placement-grace, position-range/delay/fly checks with teleport grace and anti-false-positive controls | Synthetic teleport and fast-movement tests pass; legitimate teleport/elytra/creative cases behave per config; disabled by default until validated |
| **G12** | Legacy platform track | Assess separate Java 17/legacy builds or runtime modules. First target a documented modern-legacy range (for example 1.20.x) and Java 17 where feasible; only then evaluate older 1.8–1.19 support | CI matrix, artifact naming and support policy are explicit; no claim of 1.8+ compatibility without live validation; architecture decision record covering API incompatibilities and maintenance cost |

### P2 — lower-risk parity/convenience

| ID | Gap | Deliverable | Acceptance criteria |
|---|---|---|---|
| **G13** | Gameplay mechanics suite | Optional, off-by-default cooldowns/guards similar to public LPX mechanics (nether-portal reuse, arrow velocity, shears, trapdoor/rail redstone, container-interaction delay, break-close-inventory), with clear scope notes | Each guard independently configurable and tested; disabled defaults do not change gameplay; conflict matrix with common plugins documented |
| **G14** | Outbound item stripping | Opt-in component/NBT strip with per-component allow/deny lists, creative and set-slot options, and client-compatibility warnings | Test clients receive the expected stripped items; defaults off; no data loss in inventories when enabled; rollback documented |
| **G15** | AxiomPaper and niche compatibility switches | Explicit compatibility profile and diagnostics for AxiomPaper, plus a documented test procedure for forks with different packet pipelines | Reproducer passes with profile on/off; status shows active profile; unknown fork fails with clear guidance |
| **G16** | Operator conveniences | Optional update notification (no secret data), `/aps kick <player> <message>` where permitted, clear-debug-log command, hidden-command option, external-config support, optional bStats-equivalent only if privacy-reviewed | Commands respect permissions; no player-controlled data in operator commands; update check can be disabled; config validation and docs cover new keys |
| **G17** | Maturity and independent evidence | Release cadence, public roadmap/issues, reproduce guides, external server reports (with consent), and a licensed LPX benchmark when an operator supplies a jar | At least one independent third-party verification or benchmark with published method/hardware; no marketing claim before evidence exists |

### What not to copy blindly

- Do not emulate `ALL` item-decoding suppression by default without documenting and testing item ghosting/creative breakage; prefer structural caps and a `SMART`/policy mode with explicit behavior.
- Do not turn on unrestricted packet logging or Discord webhooks by default; keep logs bounded, redacted and opt-in.
- Do not adopt `silent-failures` or fail-open exception behavior as a default; Aegis's fail-closed startup is a strength. Add explicit policy only with clear risk documentation.
- Do not claim universal NettyCrasher parity or measured superiority over LPX: G1 is implemented and live-tested in this repository, but LPX decode-suppression internals and a licensed head-to-head benchmark remain unavailable.
- Do not claim LPX superiority or inferiority in performance without a licensed jar and a reproducible head-to-head benchmark.

---

## 11. Scenario comparison

| Scenario | LPX public position | Aegis 2.31.0 position | Verdict |
|---|---|---|---|
| Legitimate player has a lag spike and flushes a burst of packets in one tick | Claims accurate spam-packet accounting and a VL system that prevents false flags when players lag; exact algorithm not public | Excess packets are dropped; at most one VL per 1 s episode; unit and live tests show 8 dropped packets in one burst produce 1 VL and no kick | **Aegis verified**; LPX claim remains vendor-reported |
| Sustained spam by an attacker | VL/punish config per check; global clear task, per-check buffers/min/max VL | Excess packets dropped; each family's episode-gated level accumulates by policy weight to max-vl; action kick and punish command can be configured per family; an attacker below threshold remains connected with packets dropped | **Both address it**; Aegis now has independent per-family policy/punish; LPX still has broader check types and byte-band rules |
| Small, deeply nested item/NBT payload that burns Netty decode CPU | Explicit NettyCrasher defense, default `SMART` item-decoding suppression, item/NBT depth and count limits | Pre-decode raw cap/policy (`structural` default, opt-in predecode deny modes) plus recursive item/component/NBT/profile budgets; G1 corpus measures guard-on and guard-off event-loop latency | **G1 delivered in 2.31.0** — both address the failure class; no licensed LPX head-to-head and LPX exact suppression internals remain undisclosed |
| Schematic/printer player places many blocks | Automatic printer-mode detection, place threshold, disable delay, printer alerts and API, claiming no false kicks | Manual `aegisps.builder` or auto-detection after 10 placements in 2 s; only the use-item bucket is multiplied (4x default) for 30 s idle; total/frame/payload/command limits and a bounded overflow remain | **G3 closed — both address printer false kicks; LPX retains Printer API/place-specific breadth** |
| Bedrock/Geyser player | Explicit `geyser` option | Floodgate detection (optional reflection) or explicit name list gives per-session rate scaling (2x default); payload/command/hard-size, pre-login and IP/global controls stay active; status/API diagnostics | **G4 closed** — LPX has a direct Geyser switch; Aegis adds explicit list and fail-closed detection; no live Geyser client was available |
| Handshake bot, connection flood, proxy-forwarded identities | Explicitly disclaims bot/DDoS/proxy-level protection | Admission buckets, per-IP/global limits, adaptive anti-bot, attack mode/panic, forwarded IP resolution | **Aegis documented lead** |
| Server is attacked by a packet exploit and operator needs a trace | Heavy-packet logger, player/packet filters, console/file/both, Watchdog, recent alerts stored for 14 days | Persisted alert history for 14 days / 5000 entries with `/aps alerts history`, optional bounded Discord webhook, content-free per-player debug metadata (5,000 cap), in-memory 256-entry violation ring, status/why/violations commands | **LPX heavy-packet forensics lead; Aegis persistent alerts/webhook + privacy lead** — G5 closed, P1 gap G9 remains |
| Player uses exploit-style command/tab text | Public `command.a` and `tab.a/b` deny lists, with broad defaults and additional character matching | Editable anchored command prefixes and literal tab prefixes/substrings kick with `command-denied`/`command-suggestion-denied`; bypass player survives; details record only the matched rule; defaults are narrower | **Near-parity — G6 closed**; LPX exposes extra character-list/broader defaults |
| Server owner wants fine-grained policy per check | Per-check enable/disable, punish, min/max VL, buffers, punish-commands, action flag/drop, byte bands | Per-family VL `enabled`, drop/kick action, weight, min/max, episode/decay and punish command across all rate families plus total/frame checks; G2 delivered; no byte-band/period rules (G7) and no per-check controls for non-rate payload/command checks | **Near-parity — G2 closed; LPX still has broader check-type coverage and G7 flood-rule detail** |
| Owner runs Spigot/Purpur/PacketEvents-free or old Minecraft | Dependency-free; 1.8+; Java 17+; known incompatibilities listed | Native only on Paper/Folia; elsewhere PacketEvents required; 1.21.x/26.x; Java 21/25 | **LPX compatibility lead — P1 epic G12** |
| Owner wants offline/no-license operation and inspectable code | Paid per-network license, boot license server, closed binary, no decompilation | Free builds, no license server, source-available, reproducible tests; all rights reserved | **Aegis commercial/operational lead** |
| Operator needs automation | Printer API documented; no broad metrics/strike API described in public overview | Broader documented API for metrics, violations, blocklist, strikes and block control | **Aegis API breadth lead** |
| Voluntary or paid support and long track record | 166 updates and 153 reviews, Discord support contact, years of public history | GitHub issues, docs/tests, still a young project without comparable independent reviews | **LPX maturity lead** |

---

## 12. What would change the conclusion

The following evidence would materially strengthen or weaken this comparison:

1. **A legally licensed LPX jar and operator consent** to run the existing benchmark harness and a common test corpus. Only then can CPU, latency, false-positive and false-negative rates be compared on the same server build, hardware, config and lag traces.
2. **Published LPX test methodology** or reproducible traces for its lag/VL and NettyCrasher claims. Without those, the claims remain vendor statements.
3. **Independent third-party review** of Aegis's exploit corpus and its episode-based VL under real lag/network conditions, plus an actual Discord-delivery test in addition to the loopback webhook validation.
4. **Independent verification of G1 and the remaining P1/P2 gaps**: the item/NBT guard and corpus now exist, but a third-party review of the guard behavior and a licensed LPX head-to-head latency/FP comparison are still needed before any global superiority claim.
5. **Legacy-platform evidence**: real live runs on 1.20.x/older and Java 17 if Aegis chooses to claim those versions.

If a licensed LPX jar is supplied later, the benchmark harness in `benchmarks/` is designed to record its SHA-256 and add a comparator column. The repository must continue to refuse leaked/mirrored jars and must not redistribute LPX.

---

## 13. Bottom line and current goal status

**AegisPacketShield 2.31.0 is better than LPX on the public evidence in several meaningful areas** — connection-level admission and anti-bot, proxy identity, per-family VL policy, item/NBT decode protection, operator diagnostics/API, offline/no-license deployment, source inspectability and published test/benchmark reproducibility. Its explicit episode-based per-family VL is a concrete, tested answer to a real lag-burst false-kick flaw; 2.26.0 added a bounded persisted alert journal and optional Discord-compatible webhook; 2.27.0 added tested command/tab-completion content rules; 2.28.0 added a bounded, alerting builder/printer mode; 2.29.0 added a bounded Geyser/Floodgate Bedrock profile with explicit-list fallback; 2.30.0 added per-family VL policies, weights, thresholds and safe punish commands; 2.31.0 closes G1 with a raw-cap/decode-policy guard, recursive item/NBT budgets and a reproducible decoder latency corpus.

**LPX still leads on public evidence in** broader per-check coverage and buffer/byte-band flood conditions, item-content and window/creative anomaly heuristics, per-check exception/watchdog policy, AxiomPaper compatibility, Printer API/place-specific breadth, heavy-packet forensic logging, legacy Java/Minecraft and dependency-free non-Paper coverage, and long-term market maturity. All P0 gaps (G1–G6) are now closed; P1/P2 gaps (G7–G17) remain.

Because those P1/P2 gaps and independent evidence are real and material, the public-feature objective is **not complete**. Head-to-head performance and false-positive results still require a licensed LPX jar and operator consent.

---

## 14. Sources

- [Archived official LPX AntiPacketExploit product page, v3.7.7, 2025-12-17](https://web.archive.org/web/20251217062110/https://builtbybit.com/resources/lpx-antipacketexploit.15709/) — overview, price, license/terms, commands, known incompatibilities, reviews/update counts.
- [Live product URL](https://builtbybit.com/resources/lpx-antipacketexploit.15709/) — returned HTTP 403 to automated retrieval on 2026-12-28; cited for identification only.
- [Public LPX config gist linked from the product page](https://gist.github.com/Ytnoos/2d138baa0eac22eaedd37ba44847c139) — gist page last update timestamp 2026-09-24.
- [Pinned raw config revision used for counts](https://gist.githubusercontent.com/Ytnoos/2d138baa0eac22eaedd37ba44847c139/raw/c7fcfa73d1484c46b1226f7078f41015179f1e2c/config.yml) — 897 lines, 12 families, 50 check blocks, 49 enabled, 3 `punish: false`.
- AegisPacketShield [README.md](README.md), [CHANGELOG.md](CHANGELOG.md), [SECURITY.md](SECURITY.md), [default config](src/main/resources/config.yml), [benchmark README](benchmarks/README.md) and the repository test/live records for 2.25.0.
- Final 2.31.0 artifact: `AegisPacketShield-2.31.0.jar`, 369,490 bytes, SHA-256 `753a0034218125f0a5f2195a47b0038b83659f34b4a7f13291c1896ee60ce11c`.

*Completion of this comparison does not imply completion of the product goal. See section 10 for the open work.*
