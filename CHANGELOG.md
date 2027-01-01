# Changelog

All notable changes to AegisPacketShield are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/).

## [2.31.0] - 2027-01-01

### Added

- **Item/NBT decode guard (`packet-guard.item-guard`)**, closing comparison gap
  G1 — bounded item/NBT/component structure protection for serverbound
  creative-slot and container-click packets:
  - **Pre-decode raw item-packet cap and decode policy** on both runtimes.
    Native mode installs a guard after decompression and immediately before
    Paper/Folia's packet decoder; PacketEvents mode applies the same cap/policy
    before Aegis constructs any item wrapper. Target packet ids are resolved
    from the live decoder dispatch table (no hardcoded version ids).
  - `item-decoding-policy`: `structural` (default; no stripping/rewriting,
    no deliberate ghosting), `creative` (reject every creative-slot packet
    before decode; creative updates may ghost), `all` (reject every
    creative-slot and container-click packet before decode; inventory clicks
    may ghost and stop applying — emergency use only).
  - **Recursive post-decode item/NBT/component budgets:** `max-item-depth: 4`,
    `max-items-per-packet: 1458`, `max-nbt-depth: 64`,
    `max-nbt-elements-per-packet: 1800`, `max-list-array-elements: 256`,
    `max-profile-properties: 16`, `max-profile-bytes: 8192`,
    `max-components-per-item: 128` and `max-item-packet-bytes: 65536`.
    Checks are `item-packet-bytes`, `item-decode-policy`, `item-depth`,
    `item-count`, `item-components`, `item-nbt-depth`, `item-nbt-elements`,
    `item-list-elements`, `item-profile-properties`, `item-profile-bytes` and
    `item-malformed` (cyclic/unreadable graphs fail closed).
  - Handles native `ItemStack`/`DataComponentPatch`, PacketEvents
    `ItemStack`/NBT, authlib record accessors, and Paper 1.21.11/26.x
    component map/field, `ItemStackTemplate` and partial-profile shapes.
  - All item-guard keys are strictly validated with exact YAML paths; invalid
    policies/ranges/missing fields fail closed, and legacy configs without the
    section use the safe `structural` defaults.
- **Item-guard observability:** `itemViolations` and `itemDecodeDenials`
  counters in `AegisMetrics`, a `Item guard:` line in `/aps status`, and
  `item-*` entries in `/aps violations`/recent history. The pre-2.31.0
  16-argument `AegisMetrics` constructor remains available with zero new
  counters.
- **G1 decoder corpus and latency probe** under `benchmarks/g1/`: a test-only
  event-loop latency probe, a reproducible two-wave hostile-item corpus
  (predecode raw-byte cap and structural NBT-depth), guard-on/guard-off
  comparison on Paper 1.21.1 native and forced PacketEvents 2.15.1, and
  committed JSON/report results.

### Changed

- Native pipeline now includes `aegisps_item_decode` before the decoder; it is
  repositioned after Paper's decompressor when compression is negotiated.
- Native `packet-guard` item-packet validation now recursively inspects
  creative-slot and container-click items after decode.
- PacketEvents runtime applies the item raw cap/policy before item wrapper
  decode and recursively checks PacketEvents item stacks.
- Version 2.31.0 build; banner text regenerated locally (not uploaded to
  Modrinth).

### Validation

- **148 unit tests** pass (`mvn clean verify`), 18 new for G1: item/NBT/
  component budgets and boundaries (depth, elements, list/array, profile
  properties/bytes, nested items, component count), empty/cyclic/unreadable
  handling, native record-accessor profile shapes, 26.x patch/template
  shapes, opaque Iterable chat components, `PacketInspector` integration and
  strict item-guard config validation.
- **46/46 live checks** on the final 2.31.0 build: **23/23** on Paper 1.21.1
  native Netty and **23/23** on Paper 1.21.1 forced onto PacketEvents 2.15.1.
  Each run verified legitimate creative-slot and window-click packets stayed
  connected; real oversized/depth/element/list/profile/components/nested-item
  payloads kicked with the expected `item-*` check; `/aps status` reported 9
  structural violations and `/aps violations` listed the checks; reload to
  `creative` denied creative-slot but accepted a click; reload to `all` denied
  both; `itemViolations=12` and `itemDecodeDenials=3`; clean shutdown and no
  Aegis plugin errors (an external PacketEvents update-check 403 is not an
  Aegis error).
- **G1 corpus** ran on the final jar in both runtimes; see
  [benchmarks/results/2027-01-01-g1/report.md](benchmarks/results/2027-01-01-g1/report.md)
  for host-specific latency and guard-on/guard-off results. Guard-on runs
  reject all 24 predecode-bytes clients and all 12 structural-depth clients
  with the expected checks. Guard-on native p99/max was 0.29/0.57 ms
  (predecode) and 9.58/27.58 ms (structural); PacketEvents was 0.63/1.13 ms
  and 0.31/12.87 ms — all within the agreed p99 <= 50 ms and max <= 250 ms
  budget. The guard-off predecode baseline reached native p99/max
  103.48/121.28 ms and PacketEvents 62.42/79.13 ms.
- This item/network-policy release did not re-run 26.x or Purpur live; 26.4.1
  decoder/component class shapes were inspected and their reflection paths
  unit-tested. The remaining open comparison gaps are P1/P2 (G7–G17).
- **Hybrid-core smoke on the released 2.31.0 jar:** Arclight NeoForge
  1.21.1-1.0.1 (NeoForge 21.1.192, Create 6.0.6, PacketEvents 2.15.1) passed
  11/11 checks with Aegis in `packetevents-compat` mode: real NeoForge client
  join, session binding (`Online: 1`, `Active sessions: 1`), play packets
  inspected (28 → 31), `Item guard:` status, clean shutdown and no
  Aegis/PacketEvents errors. Scope: startup/lifecycle/play-pipeline only; the
  full hostile G1 payload matrix was not rerun on Arclight, and a vanilla-only
  protocol client did not complete NeoForge configuration (use a matching
  NeoForge client).

### Notes

- No generated images were uploaded to Modrinth for this release;
  `modrinth.md` remains text-only and the gallery/icon are untouched.
- `item-decoding-policy: creative|all` intentionally blocks item packets before
  decode and can cause item ghosting for affected players; the default
  `structural` policy is the safe, non-stripping mode. Keep
  `max-item-packet-bytes` tuned with the G1 latency corpus.
- This closes **G1** in [LPX_COMPARISON.md](LPX_COMPARISON.md). No open P0
  comparison gap remains; P1/P2 work remains for overall feature/evidence
  superiority.

## [2.30.0] - 2027-01-01

### Added

- **Per-family Violation Level policies (`packet-guard.violation-level.family-policies`)**
  closing comparison gap G2:
  - independent episode-gated VL state per rate family instead of one shared
    session counter; keys are the 34 rate families plus `total`, `frame-rate`
    and `frame-bytes` (`builder-place` uses the `use-item` policy and
    `use-item: false` disables both);
  - optional per-family `enabled`, `action` (`drop` or `kick`),
    `weight` (1–100 VL per episode), `min-vl`/`max-vl` (floor and family kick
    threshold), `episode-seconds`, `decay-seconds` and `punish-command`;
  - omitted policy fields inherit global `kick-at`, episode/decay and defaults
    `action: drop`, `weight: 1`, `min-vl: 1`, `max-vl: kick-at`, no punish
    command; unknown families/fields, invalid actions, min>max, out-of-range
    values and multiline/super-long punish commands fail closed;
  - `enabled: false` removes that family's rate bucket while other checks stay
    active; `action: kick` disconnects on first excess; `violation-level.enabled:
    false` restores immediate kicks for all enabled policies;
  - optional `punish-command` runs as console after a policy kick with only
    server-controlled `%player%` and `%check%` placeholders expanded
    (single-pass, no `%detail%`/player content, leading `/` removed).
- Shared `RateViolationLevel` weighted/min-floor support, `RateViolationState`
  per-family map, and `PunishCommands` expansion helper; native frame/packet
  handlers and PacketEvents runtime apply policies to total, frame-rate,
  frame-bytes and per-family buckets. A configured punish command only runs
  when a rate policy actually kicks.

### Changed

- **Intentional VL aggregation change from 2.29.0:** one shared session VL is
  replaced by independent per-family levels, so mixed-family events no longer
  sum toward a single threshold. Within one family, a lag burst still awards
  at most one weighted episode per `episode-seconds`.

### Validation

- **130 unit tests** pass (10 new): per-family defaults/overrides/inheritance,
  unknown family/field rejection, action/weight/range/min-max validation,
  independent episode-gated family levels, min-floor/weight/decay/reset,
  `action: kick`/disabled/global-VL-off behavior, punish placeholder expansion
  and injection resistance.
- **22/22 live checks** pass on the final 2.30.0 build:
  - **11/11** on Paper 1.21.1 native Netty;
  - **11/11** on Paper 1.21.1 forced onto PacketEvents 2.15.1.
- Live config set `use-item` burst 2/rate 0.0001/s with a family override
  `weight: 2`, `min-vl: 2`, `max-vl: 4` and
  `punish-command: "say PUNISH %player% %check%"`. Each run verified: six real
  `block_place` packets produced 4 rate violations while the family stayed
  below `max-vl` and the client stayed connected; a later episode reached
  `max-vl` and kicked with `packet-rate:use-item`; the punish command ran as
  `say PUNISH PolicyProbe packet-rate:use-item`; `/aps status` counted five
  rate violations (the kick stopped further processing); `/aps violations`
  recorded the family kick; shutdowns were clean with no plugin errors.
  `action: kick`, `enabled: false`, per-family decay and other families are
  unit-tested. This policy-only release did not re-run 26.x or Purpur; other
  semantics are unchanged from 2.29.0.

### Notes

- No generated images were uploaded to Modrinth for this release; `modrinth.md`
  remains text-only and the gallery is untouched.
- This closes **G2** in [LPX_COMPARISON.md](LPX_COMPARISON.md). The only
  remaining open P0 gap is G1 item/NBT/Netty decode protection.

## [2.29.0] - 2027-01-01

### Added

- **Geyser/Floodgate Bedrock profile (`packet-guard.bedrock-profile`)** closing
  comparison gap G4:
  - optional Floodgate API lookup via reflection (`detect-floodgate: true`);
    Floodgate is not a build or runtime dependency and lookup fails closed to
    the normal Java profile when its API is absent or unavailable;
  - explicit case-insensitive `players` name list for Bedrock users when
    Floodgate detection is unavailable or disabled;
  - `rate-multiplier: 2.0` (range 1.0–5.0) scales only per-session frame, byte,
    total-packet and packet-family budgets, including the builder bucket;
    payload/command/hard-size checks, pre-login admission, IP/global limits,
    attack mode and adaptive pressure semantics remain active;
  - Floodgate-aware session classification on join and `/aps reload`;
  - `/aps status` adds `Bedrock profile`, `Floodgate detection`, `API`
    (available/unavailable), `Rate scale` and `Active sessions`;
  - public API adds `bedrockStatus()` and `BedrockStatus`.
- New `BedrockDetector` reflection helper and shared session profile flag;
  both native and PacketEvents runtimes apply the multiplier to frame and
  packet budgets.

### Validation

- **120 unit tests** pass (5 new): Bedrock-profile defaults, legacy fallback,
  explicit-player normalization, multiplier range and list type rejection, plus
  `BedrockStatus` active/inactive snapshots and invalid values.
- **28/28 live checks** pass on the final 2.29.0 candidate:
  - **14/14** on Paper 1.21.1 native Netty;
  - **14/14** on Paper 1.21.1 forced onto PacketEvents 2.15.1.
- Live config listed `AegisBedrock`, disabled builder mode, set `use-item` to
  burst 2 with effective rate 0.0001/s and set the profile multiplier to 4.0.
  Each run verified:
  - initial status: profile enabled, Floodgate detection enabled, API
    unavailable (no Floodgate plugin installed), 400% rate scale and zero
    active sessions;
  - a regular Java client's six `block_place` packets produced 4 rate
    violations against the normal burst of 2 and stayed connected;
  - the listed Bedrock client showed one active profiled session, sent eight
    placements with no additional rate violations against the scaled burst of
    8, then ten more placements produced ten additional violations (14 total)
    while the client stayed connected in one VL episode;
  - the active-session count returned to zero on disconnect;
  - clean shutdowns with no plugin errors.
- The explicit `players` list path was live-tested; Floodgate-compatible API
  detection was compiled, and correctly failed closed to unavailable without
  the plugin. No real Geyser/Floodgate client was available. This profile-only
  release did not re-run 26.x or Purpur; other semantics are unchanged from
  2.28.0.

### Notes

- Bedrock profile is a bounded rate relaxation, not a bypass. Detection via
  Floodgate or names is best-effort and fails closed; names in `players` apply
  to any player using that name. `rate-multiplier: 1.0` removes the relaxation.
- This closes **G4** in [LPX_COMPARISON.md](LPX_COMPARISON.md). Remaining open
  P0 gaps are G1 item/NBT/Netty decode protection and G2 per-check VL/punish
  policy.
- Per operator instruction, no generated images were uploaded to Modrinth for
  this release. A follow-up text-only sync also removed the README banner
  embed from the Modrinth description; `modrinth.md` now contains no image
  embeds.

## [2.28.0] - 2027-01-01

### Added

- **Builder/printer mode (`packet-guard.builder-mode`)** closing comparison gap
  G3:
  - new `aegisps.builder` permission for explicit manual mode, default `false`
    and deliberately not a child of `aegisps.admin`;
  - optional auto-detection after `place-threshold` block-placement packets
    within `window-seconds` (default 10 placements in 2 s), active for
    `idle-seconds` after the last placement (default 30 s, refreshed while
    placing);
  - while active, only the per-session `use-item` token bucket is scaled by
    `rate-multiplier` (default `4.0`, allowed `1.0`–`20.0`). Total-packet,
    frame, byte, payload and command/tab limits remain unchanged, and adaptive
    pressure still scales the builder bucket down;
  - automatic activation emits one content-free `builder` alert per activation;
  - `/aps status` adds `Builder mode`, `Auto-detect`, `Active sessions` and
    `Use-item cap`; the public API adds `builderStatus()` and `BuilderStatus`.
- **Shared `BuilderModeTracker`:** pure per-session threshold/window/idle state
  used by both runtimes. Native mode recognizes `ServerboundUseItemOnPacket`;
  PacketEvents compatibility recognizes `PLAYER_BLOCK_PLACEMENT`. Budgets add a
  separate `builderPlaces` bucket built from `use-item` × multiplier and scaled
  by adaptive pressure.

### Validation

- **115 unit tests** pass (8 new): tracker threshold/window/refresh/idle/reset
  behavior, manual permission and auto-off/disabled modes, builder bucket burst
  and adaptive scaling, `BuilderStatus` validation, builder config defaults,
  legacy fallback, custom values and range/blank-permission rejection.
- **24/24 live checks** pass on the final 2.28.0 candidate:
  - **12/12** on Paper 1.21.1 native Netty;
  - **12/12** on Paper 1.21.1 forced onto PacketEvents 2.15.1.
- Live config used a 3-placement threshold, 2 s idle expiry and
  `use-item: { rate: 0.0001, burst: 2 }` with `rate-multiplier: 4.0`:
  - initial `/aps status` showed builder enabled/auto-detect enabled, zero
    active sessions and a 400% use-item cap;
  - six real `block_place` packets left the client connected with zero rate
    violations; status showed one active builder session;
  - the next 20 placements produced exactly 16 rate violations (bounded builder
    bucket) while the client stayed connected because they fell in one VL
    episode;
  - `alerts-history.log` recorded one `builder` activation alert with the
    player's real name and the automatic placement text;
  - after 2.2 s idle, `/aps status` reported zero active builder sessions and
    the client was still connected; shutdowns were clean with no plugin errors.
- This builder-mode-only release did not re-run 26.x or Purpur; packet, frame,
  VL, adaptive-rate, strike, proxy, alert-journal and command/tab semantics are
  unchanged from 2.27.0.

### Notes

- Builder mode is a bounded relaxation, not a bypass. Auto-detection can be
  triggered by a malicious builder, so the multiplier is capped and can be
  disabled with `auto-detect: false` plus explicit permission grants.
- This closes **G3** in [LPX_COMPARISON.md](LPX_COMPARISON.md). Remaining open
  P0 gaps are G1 item/NBT/Netty decode protection, G2 per-check VL/punish
  policy, and G4 Geyser/Bedrock.

## [2.27.0] - 2026-12-28

### Added

- **Command content rules (`packet-guard.command-rules`)** closing comparison
  gap G6:
  - `blocked-command-prefixes` — anchored slash-command prefixes checked
    case-insensitively after whitespace collapse and leading-slash
    normalization; commands may arrive with or without a leading `/`;
  - `blocked-tab-prefixes` and `blocked-tab-substrings` — literal,
    case-insensitive tab-completion rules; trailing spaces remain significant;
  - `enabled: true` by default with conservative defaults: WorldEdit
    calculation/evaluation (`//calc`, `//eval`, etc.), HolographicDisplays
    `readtext`, PermissionsEx promote/demote forms, Multiverse selector forms
    and `/$`; tab prefixes `//to`/`//calc `; tab substrings
    `targetoffset`/`for(`/`^(`;
  - `/execute`, generic `/promote`/`/demote`, single-slash `/to `/`/calc ` and
    the broad `*.` tab pattern are deliberately **not** defaults; operators can
    add them when their policy requires them.
- **New checks:** `command-denied` and `command-suggestion-denied`. A match
  cancels the packet and kicks immediately; the alert/violation detail includes
  only the matched rule (for example `matched blocked command prefix /mv help ^`),
  never the player's submitted command text. Details are therefore safe for
  `/aps violations`, alerts and `alerts-history.log`.
- Matching order is field-length first, then content rules. `aegisps.bypass` and
  `bypass-players` skip the command/tab rules with the rest of packet guard;
  connection and frame limits still apply.

### Engineering

- New `CommandText` normalizer: command text is stripped, whitespace-collapsed,
  given one leading slash when absent and lower-cased; tab-completion text is
  lower-cased but not trimmed, so rules such as `"/to "` keep their exact
  trailing-space meaning.
- New shared `CommandRuleMatcher` is used by native `PacketInspector` and
  PacketEvents `CompatPacketRules`; configuration values are validated,
  normalized, de-duplicated and fail closed on blank entries.
- PacketInspector and CompatPacketRules still enforce the existing command and
  suggestion length caps before the content rules; no other packet, VL, adaptive
  rate, strike, proxy or alert-journal semantics changed.

### Validation

- **107 unit tests** pass (8 new): command normalization/slash addition,
  whitespace/case handling, anchored prefix matching, tab prefix/substring
  matching, disabled/empty rules, detail privacy, config defaults/legacy
  fallback/custom lists/blank-rule rejection, and native + compatibility
  integration ordering.
- **32/32 live checks** pass on the final 2.27.0 candidate:
  - **16/16** on Paper 1.21.1 native;
  - **16/16** on Paper 1.21.1 forced onto PacketEvents 2.15.1.
- Each live run verified:
  - a tab-complete `//calc …` packet was rejected with
    `command-suggestion-denied` and detail `matched blocked tab prefix "//calc "`;
  - a `chat_command` matching `/mv help ^` was rejected with `command-denied`;
  - an allowed `/list` command and tab completion kept the client connected;
  - the configured bypass player `AegisBypassProbe` could send the blocked
    command/tab and stayed connected;
  - `/aps violations` showed exactly two entries with both checks and no secret
    argument text; `/aps status` reported 2 payload violations;
  - `alerts-history.log` contained exactly two rule alerts and no player command
    text; only those two kick alerts were delivered to staff;
  - shutdown was clean and no plugin errors appeared.
- Test config used `alerts.cooldown-seconds: 0.0` so both separate alerts were
  delivered and persisted; production keeps its 5 s default. This release is
  command-rule-only; 26.x and Purpur were not re-run.

### Notes

- These are literal policy rules, not an anti-cheat. Adding broad patterns can
  kick legitimate commands or tab completion; test custom lists on staging.
- This closes **G6** in [LPX_COMPARISON.md](LPX_COMPARISON.md). Remaining open
  P0 gaps are G1 item/NBT/Netty decode protection, G2 per-check VL/punish
  policy, G3 printer/Schematica and G4 Geyser/Bedrock.

## [2.26.0] - 2026-12-28

### Added

- **Persisted alert journal** at `plugins/AegisPacketShield/alerts-history.log`.
  Accepted alerts (after the per-category cooldown, with suppressed counts
  folded in) are retained newest-first for **14 days** and capped at **5000
  entries** by default; older entries are pruned by age and in batches to
  about 90% of the cap. Each record stores timestamp, category and the
  generated alert text only (player/guard-key/check/detail metadata; no chat,
  command or book content).
- **`/aps alerts history [page]`** (permission `aegisps.command.status`) lists
  the persisted history, 8 entries per page and newest first, with age,
  category and message. Help, tab completion and invalid/extra-argument
  handling were extended. `/aps alerts` remains the per-player alert toggle.
- **Optional Discord-compatible webhook** at `alerts.webhook-url` (empty
  disables; absolute `http://` or `https://` only). A secret URL is validated
  at load and never written to logs; delivery failures log only an HTTP status
  or exception class. JSON payloads include `allowed_mentions.parse: []`,
  strip controls and cap content below Discord's 2000-character limit.
- **New `alerts.history` config:** `enabled: true`, `retention-days: 14`
  (range 1–3650), `max-entries: 5000` (range 100–100,000). Configs missing
  the section or `webhook-url` use those defaults; invalid values fail closed
  with the exact YAML path.

### Engineering

- Alert history writes go through one daemon writer with a bounded 4096-task
  queue: normal records append a tab-separated, escaped line; retention/cap
  compaction and shutdown atomically rewrite the file. A hard crash before the
  writer drains can lose the newest records while the in-memory newest records
  remain available immediately.
- Webhook delivery uses one daemon worker, a bounded 64-notification queue,
  3s connect / 5s request timeouts and at most three attempts with 300 ms then
  600 ms backoff for transport errors, HTTP 429 and 5xx. Other non-2xx
  responses are not retried; queue-full and final-failure warnings never
  include the secret URL.
- `AlertService` and `CompatAlertService` share a new `AlertJournal`;
  `alerts.cooldown-seconds` is now read by the services themselves, including
  after `/aps reload`, rather than being passed at each call site. Both
  runtimes route packet, IP-auto-block, adaptive and attack alerts through the
  same journal.

### Validation

- **99 unit tests** pass, including alert-history append/restart, retention,
  batched cap eviction, disabled history, escape/parse round trips, webhook
  JSON sanitization/truncation, asynchronous local HTTP delivery, 5xx retry
  then success, 4xx rejection and secret-safe log checks, plus alert config
  defaults/legacy fallback/range validation.
- **42/42 live checks** pass on the final 2.26.0 candidate: 21/21 on Paper
  1.21.1 native and 21/21 on Paper 1.21.1 forced onto PacketEvents 2.15.1.
  Each run triggered a real `rename-item-length` payload kick, received one
  local loopback webhook with `application/json`, expected check text and
  `allowed_mentions.parse: []`, confirmed the webhook secret path was absent
  from the server log, found one record in `/aps alerts history` and
  `alerts-history.log`, then found the same single record after a clean
  restart with no webhook resend and no plugin errors.
- **Scope:** this is an alert-only release. Packet, frame, VL, adaptive-rate,
  strike and proxy semantics from 2.25.0 are unchanged; 26.x and Purpur were
  not re-run for this feature.

### Notes

- Alert persistence and webhook delivery are **best-effort**: bounded queues
  drop under prolonged outage/backlog instead of blocking server threads, and
  there is no guaranteed delivery or custom proxy setting. Treat the webhook
  URL as a credential; the default history retains generated player/IP/check
  metadata for 14 days, so tune retention or disable history to fit your
  privacy policy.
- This closes gap **G5** in [LPX_COMPARISON.md](LPX_COMPARISON.md): persistent
  alert history with retention and a Discord-compatible webhook. Remaining
  open P0 gaps from the public comparison are item/NBT/decode protection,
  per-check policy, printer/Schematica, Geyser/Bedrock, and command/tab rules.

## [2.25.0] - 2026-12-28

### Fixed

- **Lag-burst false kicks in the rate Violation Level (VL):** 2.24.0 added one
  VL per dropped packet, so a legitimate client flushing many queued packets in
  one tick could jump straight to `kick-at` and receive the false kick VL was
  intended to prevent.
- VL is now episode-based: at most **one VL per `episode-seconds`** (default
  1 second), regardless of how many packets a burst drops. One VL still decays
  per `decay-seconds`; the drop is the protection and `kick-at` is session
  hygiene.
- The episode gate applies in both native frame/packet handlers and the
  PacketEvents runtime through the shared `RateViolationLevel`; reset clears the
  gate along with the level, and rate-violation counters still count every
  dropped packet.

### Added

- **`packet-guard.violation-level.episode-seconds`** (default `1`, allowed
  `1..3600`). Configs missing only this key use 1 second; invalid values fail
  closed with a settings error.
- Unit coverage for one-level-per-burst, cap at `kick-at`, sustained episodes
  with decay, reset after quiet time, config default/legacy fallback and range
  rejection.

### Changed

- **Intentional rate-kick timing change from 2.24.0:** a burst now adds at most
  one VL, so reaching the kick threshold requires episodes spread over time.
  Payload, oversized-frame and malformed pre-zlib violations remain immediate
  kicks and bypass VL.
- Validation on the final 2.25.0 build: **87 unit tests** and **24/24 live
  checks** — 12/12 on Paper 26.4.1 native and 12/12 on Purpur 26.4 with
  PacketEvents 2.15.1. With a near-zero `rename-item` rate and burst 2, a
  10-packet burst dropped 8 packets, awarded only 1 VL and kept the client
  alive; three later episodes reached VL 4 and stayed alive; decay plus another
  episode stayed below the threshold; one more episode reached VL 5 and kicked
  with `packet-rate:rename-item`. A payload violation still kicked immediately
  with `rename-item-length`; `/aps status` reported 21 rate violations,
  1 payload violation, zero auto-blocks, and both runs shut down cleanly.
- No LPX jar was used or inspected; this remains parity with publicly described
  behavior, not an empirical head-to-head benchmark.

### Documentation

- Added [LPX_COMPARISON.md](LPX_COMPARISON.md): a public-evidence comparison
  against the archived official LPX v3.7.7 page and its linked public config
  (12 check families, 50 check blocks). It separates Aegis strengths from open
  gaps, records what cannot be concluded without a licensed LPX jar, and defines
  a prioritized closure plan covering item/NBT and Netty decode protection,
  per-check VL/punish policy, printer and Geyser profiles, durable alerts and
  webhooks, forensic logging, command/tab rules and legacy-version support.

## [2.24.0] - 2026-12-28

### Added

- **Per-session Violation Level (VL) for rate limits (LPX-style false-flag mitigation):**
  - New `packet-guard.violation-level` section:
    `enabled: true`, `kick-at: 5`, `decay-seconds: 30`.
  - Excess total-packet, per-family packet, frame-rate and byte-rate events now
    drop only the offending packet/frame and add 1 VL instead of disconnecting
    immediately.
  - One VL decays every `decay-seconds` without another violation; the session
    is kicked when VL reaches `kick-at`.
  - Payload, oversized-frame and malformed pre-zlib violations remain immediate
    kicks and bypass VL.
  - `enabled: false` restores the previous immediate-kick behavior; older
    configs without the section receive the new defaults.
  - Implemented in native frame/packet handlers and the PacketEvents runtime
    using a shared `RateViolationLevel`; existing rate violation counters still
    increment for every dropped excess packet/frame.

### Notes

- **Intentional rate-enforcement change from 2.23.0:** excess rate packets are
  now dropped per session instead of kicking on the first excess. Payload and
  size checks are unchanged.
- Existing final-build evidence remains applicable to unchanged paths:
  48/48 pre-zlib, 30/30 restart persistence, 18/18 `/aps strikes`, 8/8 strike
  API, 26/26 automatic-cap, 34/34 blocklist-status, 36/36 structure/jigsaw,
  58/58 strike-clear, 26/26 recipe/cookie, 40/40 `/aps why`, 48/48
  `/aps violations` and 26/26 immediate-persistence checks, plus the Paper
  26.4.1 benchmark (24/24 runs). Earlier payload/rate runs remain valid for
  payload checks and rate-bucket detection; rate-kick timing is superseded by
  the VL validation below.
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar); this
  release is based on its publicly described spam-counting/VL goal, not on
  inspecting or running LPX.

### Validation

- **85 unit tests** pass on the final 2.24.0 build, including RateViolationLevel
  accumulation/cap/decay/reset, config defaults/fallback/range validation and
  all previous suites.
- **18/18 live checks** on the final build: **9/9** on Paper 26.4.1 native and
  **9/9** on Purpur 26.4 auto-PacketEvents 2.15.1. A client sending excess
  valid `name_item` packets stayed connected below the threshold, still stayed
  below after a 1.4 s decay interval plus three more excess packets, and was
  kicked on the fifth accumulated VL with `packet-rate:rename-item`; a payload
  violation still kicked immediately with `rename-item-length`. `/aps status`
  reported 6 rate violations, 1 payload violation and zero auto-blocks;
  shutdowns were clean with no plugin errors.

## [2.23.0] - 2026-12-28

### Added

- **Paginated violation history for console operators (`/aps violations [page]`):**
  - Lists the same bounded 256-record, content-free in-memory history exposed
    by the public API and GUI, 8 entries per page and newest first.
  - Each entry shows age, player, IP guard key, check name and content-free
    detail (lengths/counts only).
  - Requires `aegisps.command.status`; help lists the command, invalid pages
    are rejected, and an empty history has its own reply.
  - Implemented in both native and PacketEvents command handlers using the
    existing `recentViolations` snapshot; no public API change.

### Notes

- **No packet, frame, connection, adaptive-rate, strike-policy, proxy or
  benchmark logic changed from 2.22.0.** This release only exposes existing
  read-only history in a command.
- Existing final-build evidence for unchanged paths remains applicable:
  255/255 original payload/rate checks, 48/48 pre-zlib, 30/30 restart
  persistence, 18/18 `/aps strikes`, 8/8 strike API, 26/26 automatic-cap,
  34/34 blocklist-status, 36/36 structure/jigsaw, 58/58 strike-clear, 26/26
  recipe/cookie, 40/40 `/aps why` and 26/26 immediate-persistence checks, plus
  the Paper 26.4.1 benchmark (24/24 runs).
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar).

### Validation

- **82 unit tests** pass on the final 2.23.0 build; the command is additionally
  covered by live smoke.
- **48/48 live checks** on the final build: **24/24** on Paper 26.4.1 native
  and **24/24** on Purpur 26.4 auto-PacketEvents 2.15.1. Ten real
  `rename-item-length` violations verified empty initial history, page 1 with
  the newest 8 entries in order, page 2 with the oldest 2 entries, entry
  format/detail, invalid-page handling, help output and clean shutdowns without
  plugin errors.

## [2.22.0] - 2026-12-28

### Added

- **Immediate durability for manual and API mutations:**
  - `/aps banip`, `/aps unbanip`, `/aps strikes clear` and `/aps reload` now
    flush dirty `blocked-ips.yml` / `block-strikes.yml` synchronously before
    returning.
  - `AegisPacketShieldApi.blockIp`, `unblockIp`, and both
    `clearStrikeHistory` overloads flush dirty state synchronously.
  - Both native and PacketEvents runtimes expose the same `flushState()`
    operation; automatic auto-block/strike updates remain coalesced and flush
    on maintenance/shutdown.
  - Failed reloads and no-op clears do not force unnecessary writes.
- API reference now distinguishes synchronous mutating calls from read-only
  in-memory snapshots and documents the 2.22.0 behavior note.

### Notes

- **No packet, frame, connection, adaptive-rate-policy, strike-policy, proxy
  or benchmark logic changed from 2.21.0.** This release only makes existing
  manual/API mutations durable immediately.
- Existing final-build evidence for unchanged paths remains applicable:
  255/255 original payload/rate checks, 48/48 pre-zlib, 30/30 restart
  persistence, 18/18 `/aps strikes`, 8/8 strike API, 26/26 automatic-cap,
  34/34 blocklist-status, 36/36 structure/jigsaw, 58/58 strike-clear, 26/26
  recipe/cookie and 40/40 `/aps why` checks, plus the Paper 26.4.1 benchmark
  (24/24 runs).
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar).

### Validation

- **82 unit tests** pass on the final 2.22.0 build; persistence visibility is
  covered by live smoke.
- **26/26 live checks** on the final build: **13/13** on Paper 26.4.1 native
  and **13/13** on Purpur 26.4 auto-PacketEvents 2.15.1. With four seeded
  strikes, a probe read `blocked-ips.yml` and `block-strikes.yml` immediately
  after each API/command mutation and confirmed the change before shutdown:
  API block/unblock, command ban/unban, API and command single-strike clear,
  and API all-strike clear. Empty command clear output and clean shutdowns
  were also verified.

## [2.21.0] - 2026-12-28

### Added

- **Per-IP diagnostics with `/aps why <ip>`:**
  - Shows the normalized guard key and whether the key is whitelisted.
  - Shows the active block source (manual or automatic), reason and remaining
    duration (or `permanent`).
  - Shows escalating-block strike count and last-offense age, or `none`.
  - Shows recent in-memory violation count, latest check and age, or `none`.
  - Accepts IPv4/IPv6 literals (IPv6 grouped by the configured prefix) or an
    existing guard key from `/aps listips` / `/aps strikes`.
  - Requires `aegisps.command.status`; help and tab-completion (blocked and
    strike keys) include the command, with separate usage/invalid-IP replies.
  - Implemented in both native and PacketEvents command handlers using the
    existing runtime snapshots; no public API change.

### Notes

- **Read-only diagnostics; no packet, frame, connection, adaptive-rate,
  strike-policy, proxy or benchmark logic changed from 2.20.0.**
- Existing final-build evidence for unchanged paths remains applicable:
  255/255 original payload/rate checks, 48/48 pre-zlib, 30/30 restart
  persistence, 18/18 `/aps strikes`, 8/8 strike API, 26/26 automatic-cap,
  34/34 blocklist-status, 36/36 structure/jigsaw, 58/58 strike-clear and 26/26
  recipe/cookie checks, plus the Paper 26.4.1 benchmark (24/24 runs).
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar).

### Validation

- **82 unit tests** pass on the final 2.21.0 build (command diagnostics are
  additionally covered by live smoke).
- **40/40 live checks** on the final build: **20/20** on Paper 26.4.1 native
  and **20/20** on Purpur 26.4 auto-PacketEvents 2.15.1. With seeded manual
  permanent, automatic temporary and whitelisted-blocked entries, three strike
  entries (including IPv6 `/64`), and a real `rename-item-length` violation,
  diagnostics verified every state, IPv6 normalization, tab completion,
  help/usage/invalid-IP output, API recent-violation tracking and clean
  shutdowns without plugin errors.

## [2.20.0] - 2026-12-28

### Added

- **Recipe ID and cookie response payload limits:**
  - New `packet-guard.payload-limits` keys and defaults:
    `recipe-id-chars: 128`, `cookie-key-chars: 128` and
    `cookie-payload-bytes: 5120`.
  - On 1.21.x, native reflection validates the `ResourceLocation` recipe
    fields of `ServerboundPlaceRecipePacket` and
    `ServerboundRecipeBookSeenRecipePacket`; 26.x uses numeric
    `RecipeDisplayId` values, so those packets are accepted unchanged.
  - `ServerboundCookieResponsePacket` key and payload are checked in native and
    PacketEvents runtimes (`cookie-key-length`, `cookie-payload-length`).
  - The PacketEvents validator uses the equivalent
    `CRAFT_RECIPE_REQUEST`, `SET_DISPLAYED_RECIPE` and `COOKIE_RESPONSE`
    wrappers and safely skips absent string recipe keys on 26.x.
  - Older configs without the new keys use the defaults; values are validated
    as positive integer lengths up to 1,000,000 (cookie payload bytes 0–2 MiB).
  - Debug-log descriptions include only field lengths/byte counts for these
    packets.

### Notes

- **No frame, connection, adaptive-rate, strike-policy, proxy or benchmark
  logic changed from 2.19.0.** This release expands decoded payload
  inspection; structure/jigsaw, book, sign, command, chat, container and custom
  payload checks remain unchanged.
- Existing final-build evidence for unchanged paths remains applicable:
  255/255 original payload/rate checks, 48/48 pre-zlib, 30/30 restart
  persistence, 18/18 `/aps strikes`, 8/8 strike API, 26/26 automatic-cap,
  34/34 blocklist-status, 36/36 structure/jigsaw and 58/58 strike-clear
  checks, plus the Paper 26.4.1 benchmark (24/24 runs).
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar).

### Validation

- **82 unit tests** pass on the final 2.20.0 build, including recipe and cookie
  boundaries, legacy/record accessors, numeric 26.x recipe IDs, the
  PacketEvents helpers, legacy config fallback and range errors.
- **26/26 live checks** on the final build: **8/8** on Paper 26.4.1 native,
  **8/8** on Purpur 26.4 auto-PacketEvents 2.15.1 and **10/10** on Paper
  1.21.1 native. With smoke `cookie-payload-bytes: 64`, cookie key 129 and
  payload 65 were kicked with the expected checks on all three; 1.21.1
  place-recipe and recipe-book 129 were kicked while boundary 128 was
  accepted; 26.x numeric recipe packets were accepted; `/aps status` reported
  the expected 2 or 4 payload violations, zero auto-blocks and clean shutdowns.
- Vanilla disconnect of an unsolicited cookie boundary response
  (`unexpected_query_response`) means live checks cover over-limit
  interception, while cookie boundaries (key 128/payload 5120) are covered by
  unit tests.

## [2.19.0] - 2026-12-28

### Added

- **Strike-history clearing without lifting IP blocks:**
  - `/aps strikes clear` clears all active strike-history entries and reports
    how many were removed.
  - `/aps strikes clear <ip>` clears one IPv4/IPv6 address literal (IPv6 is
    normalized by the configured prefix to its guard key), with distinct
    responses for missing history, invalid input and extra arguments.
  - Clearing requires `aegisps.command.banip`; tab-completion and `/aps help`
    include the new form.
  - `AegisPacketShieldApi.clearStrikeHistory()` returns the removed count;
    `clearStrikeHistory(ipOrGuardKey)` returns whether an entry was removed.
    Both are default methods returning zero/false for compatibility with
    existing implementers.
  - `EscalatingBlockPolicy` exposes counted `clear()` and boolean `forget(...)`;
    both native and PacketEvents runtimes share the same policy and persistence
    path.
  - Existing entries in `blocked-ips.yml` are never changed by clearing strike
    history. Cleared history persists on the next maintenance/shutdown flush,
    and a later offense from that key restarts at the base auto-block duration.

### Notes

- **No packet, frame, connection, adaptive-rate-policy, proxy or benchmark
  logic changed from 2.18.0.** This release adds operator/API control and
  persistence bookkeeping for existing strike history.
- Existing final-build evidence for unchanged paths remains applicable:
  255/255 payload/rate (original families), 48/48 pre-zlib, 30/30 restart
  persistence, 18/18 `/aps strikes`, 8/8 strike API, 26/26 automatic-cap,
  34/34 blocklist-status and 36/36 structure/jigsaw payload checks, plus the
  Paper 26.4.1 benchmark (24/24 runs).
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar).

### Validation

- **80 unit tests** pass on the final 2.19.0 build, including policy
  clear/forget counts, persistence after clear, and the existing suites.
- **58/58 live checks** on the final build: **29/29** on Paper 26.4.1 native
  and **29/29** on Purpur 26.4 auto-PacketEvents 2.15.1. With four seeded
  strike entries (IPv4 and IPv6 `/64`) and one manual block, checks verified
  API single/all clearing, command single/all clearing, IPv6 normalization,
  repeat-clear behavior, tab completion for `clear` and guard keys, help and
  status output, empty/invalid/missing/extra-argument responses, persisted
  `block-strikes.yml` cleared on shutdown, manual `blocked-ips.yml` entry
  preserved, and clean shutdowns without plugin errors.

## [2.18.0] - 2026-12-28

### Added

- **Structure and jigsaw block payload validation:**
  - New `packet-guard.payload-limits` keys and defaults:
    `structure-name-chars: 128`, `structure-metadata-chars: 128`,
    `jigsaw-name-chars: 128`, `jigsaw-target-chars: 128`,
    `jigsaw-pool-chars: 128` and `jigsaw-final-state-chars: 2048`.
  - Native Netty reflection validates `ServerboundSetStructureBlockPacket`
    name/metadata and `ServerboundSetJigsawBlockPacket`
    name/target/pool/final-state before the vanilla handler.
  - The PacketEvents compatibility runtime validates the equivalent
    `UPDATE_STRUCTURE_BLOCK` and `UPDATE_JIGSAW_BLOCK` wrappers.
  - Over-limit fields produce `structure-name-length`,
    `structure-metadata-length`, `jigsaw-name-length`,
    `jigsaw-target-length`, `jigsaw-pool-length` or
    `jigsaw-final-state-length` payload violations and the normal kick/alert
    path.
  - Older configs without the new keys use the defaults; values are validated
    as positive integers up to 1,000,000. Debug-log descriptions include only
    field lengths for these packets.

### Notes

- **No frame, connection, adaptive-rate, strike-policy, proxy or benchmark
  logic changed from 2.17.0.** This release expands decoded payload inspection;
  rate limits for structure/jigsaw and structure generation were already
  present.
- Existing final-build evidence for unchanged paths remains applicable:
  255/255 payload/rate (the original six payload families), 48/48 pre-zlib,
  30/30 restart persistence, 18/18 `/aps strikes`, 8/8 strike API, 26/26
  automatic-cap and 34/34 blocklist-status smoke, plus the Paper 26.4.1
  benchmark (24/24 runs).
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar).

### Validation

- **79 unit tests** pass on the final 2.18.0 build, covering structure/jigsaw
  validation via legacy and record accessors in the native inspector, the
  PacketEvents validator helpers, default/range config parsing and legacy
  config fallback.
- **36/36 live real-packet checks** on the final build, **12/12** on each of:
  Paper 26.4.1 native (Java 25), Purpur 26.4 auto-PacketEvents 2.15.1 (Java 25)
  and Paper 1.21.1 native (Java 21).
- Each run accepted valid boundary packets (structure name 128, jigsaw
  name/target/pool 128, jigsaw final-state 2048; smoke
  `structure-metadata-chars: 64` accepted metadata 64) and kicked six oversized
  packets with the expected check: structure name 129, metadata 65, jigsaw
  name/target/pool 129 and final-state 2049. `/aps status` reported 6 payload
  violations and zero auto-blocks; shutdowns were clean with no plugin errors.

## [2.17.0] - 2026-12-28

### Added

- **Blocklist composition and automatic-cap observability:**
  - `/aps status` adds an `Auto-block cap:` line showing active automatic and
    manual block counts, the configured
    `connection-guard.auto-block.max-entries` and automatic cap evictions since
    startup.
  - `AegisPacketShieldApi.blocklistStatus()` returns an immutable
    `BlocklistStatus` snapshot with `activeEntries`, `automaticEntries`,
    `manualEntries`, `maxAutomaticEntries` and `automaticEvictions`. It is a
    default interface method returning an all-zero inactive snapshot for
    compatibility with existing implementers.
  - `IpBlockStore` now exposes an in-memory `stats(long nowMillis)` snapshot and
    counts automatic entries removed by cap enforcement. The counter resets
    when the runtime loads the blocklist at startup and is not reset by
    `/aps reload`.
  - Expired blocks are excluded from the snapshot; the active count always equals
    automatic + manual entries. `BlocklistStatus` validates its counters.
- API documentation, README, Modrinth copy and SECURITY notes updated.

### Notes

- **No packet, frame, adaptive-rate, strike-policy, proxy or benchmark logic
  changed from 2.16.0.** This release only adds read-only observability for the
  existing blocklist and automatic cap.
- Existing final-build evidence for unchanged paths remains applicable:
  255/255 payload/rate, 48/48 pre-zlib, 30/30 restart persistence, 18/18
  `/aps strikes` command smoke, 8/8 strike API smoke, 26/26 automatic-cap
  startup smoke and the Paper 26.4.1 benchmark (24/24 runs).
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar).

### Validation

- **76 unit tests** pass on the final 2.17.0 build, including blocklist stats
  and eviction counting, reset on load, legacy flag inference and
  `BlocklistStatus` validation.
- **34/34 live API/status checks** on Java 25: **17/17** on Paper 26.4.1 native
  and **17/17** on Purpur 26.4 auto-PacketEvents. With a cap of 100 and a seeded
  `blocked-ips.yml` containing 130 legacy automatic blocks plus one manual
  block, `blocklistStatus()` returned 91 active, 90 automatic, 1 manual, cap
  100 and 40 evictions; `/aps status` showed
  `Auto-block cap: 90/100 automatic entries, 1 manual, 40 evicted since startup`;
  persisted YAML retained 90 automatic + 1 manual entries, with the oldest
  automatic entries evicted and the newest retained.

## [2.16.0] - 2026-12-28

### Added

- **Bounded automatic IP blocklist:**
  - `connection-guard.auto-block.max-entries` (default 50,000, range
    100–10,000,000) caps active automatic blocks in memory and in
    `blocked-ips.yml`.
  - When the cap is exceeded, the oldest automatic entries are evicted in a
    batch down to about 90% of the cap. Manual and permanent blocks are never
    evicted.
  - `blocked-ips.yml` now persists an `automatic` flag. Legacy entries without
    the flag are treated as automatic when their reason is
    `connection limit exceeded` or starts with `packet exploit: `.
  - Enforcement runs on auto-block creation, startup load, periodic maintenance
    and `/aps reload`; older configs without `max-entries` use the default.

### Notes

- **No packet, frame, adaptive-rate, strike-policy, proxy or benchmark logic
  changed from 2.15.0.** This release only bounds the automatic portion of the
  persistent blocklist and records its origin.
- Existing final-build evidence for unchanged paths remains applicable:
  255/255 payload/rate, 48/48 pre-zlib, 30/30 restart persistence, 18/18
  `/aps strikes` command smoke, 8/8 API smoke and the Paper 26.4.1 benchmark
  (24/24 runs).
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar).

### Validation

- **75 unit tests** pass on the final 2.16.0 build, including automatic-cap
  eviction and persistence, manual-block retention, legacy flag inference and
  config default/range validation.
- **26/26 live startup cap checks** on Java 25: **13/13** on Paper 26.4.1
  native and **13/13** on Purpur 26.4 auto-PacketEvents. With
  `max-entries: 100` and a seeded `blocked-ips.yml` containing 130 legacy
  automatic blocks plus one manual block, the API and persisted YAML showed 90
  automatic + 1 manual entries, the oldest automatic entries evicted, the newest
  retained, legacy flags inferred and written as `automatic`, and a clean
  shutdown with no plugin errors.

## [2.15.0] - 2026-12-28

### Added

- **Public strike-history API** (since 2.15.0):
  - `AegisPacketShieldApi.strikes(int limit)` returns up to `limit` active
    `StrikeInfo` entries (`ipGuardKey`, `strikes`, `lastOffense`) ordered by
    strike count (highest first) and then last-offense recency; a non-positive
    limit returns an empty list.
  - `AegisPacketShieldApi.strikeStatus()` returns a `StrikeStatus` summary
    (`trackedEntries`, configured `maxEntries`, cap `evictions` since runtime
    start).
  - Both methods are default interface methods returning empty/inactive values,
    preserving source compatibility for existing implementers; the plugin
    service overrides them and both runtimes map to the shared bounded policy.
  - New immutable API records `StrikeInfo` and `StrikeStatus` validate their
    fields; expired strike entries are never returned.
- API documentation and README examples updated for the new methods and types.

### Notes

- **No packet, frame, pre-zlib, proxy, benchmark or strike-policy semantics
  changed from 2.14.0.** The new API methods are read-only snapshots of the
  bounded in-memory strike policy; they never perform file I/O.
- Existing evidence for unchanged paths remains applicable: 255/255 payload/rate,
  48/48 pre-zlib, 30/30 restart persistence, 18/18 `/aps strikes` command smoke
  and the Paper 26.4.1 benchmark (24/24 runs).
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar).

### Validation

- **72 unit tests** pass on the final 2.15.0 build, including StrikeInfo and
  StrikeStatus validation.
- **8/8 live API smoke checks** on Java 25: **4/4** on Paper 26.4.1 native and
  **4/4** on Purpur 26.4 auto PacketEvents. With a seeded active/expired
  `block-strikes.yml`, the probe verified `tracked=2`, `max=50000`,
  `evictions=0`, ordered entries `198.51.100.10:3` then `198.51.100.20:1`,
  `strikes(1)` size 1 and `strikes(0)` size 0, clean shutdown and no exceptions.

## [2.14.0] - 2026-12-28

### Added

- **Operator strike-history visibility:**
  - `/aps strikes [page]` lists active escalating-block guard keys, 8 per page,
    ordered by strike count (highest first) and then last-offense recency, with
    the age of the last offense.
  - The header and `/aps status` show tracked guard keys, the configured
    `anti-bot.max-strike-entries` cap and cap-eviction count since startup.
  - Help and tab-completion include the new command; expired entries are hidden
    and invalid page numbers are rejected.
  - Both the native runtime and the PacketEvents compatibility runtime use the
    same policy snapshot; the public API surface is unchanged.

### Notes

- **No packet, frame, pre-zlib, proxy, benchmark or strike-policy semantics
  changed from 2.13.0.** This release only exposes the existing persistent
  strike state and cap-eviction counter to operators.
- The `block-strikes.yml` format and `anti-bot.max-strike-entries` behavior are
  unchanged.
- Existing final-build evidence remains applicable for unchanged paths:
  255/255 payload/rate, 48/48 pre-zlib, 30/30 restart persistence and the
  Paper 26.4.1 benchmark (24/24 runs).
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar).

### Validation

- **70 unit tests** pass on the final 2.14.0 build; new coverage checks strike
  snapshot ordering by strikes/recency, expired-entry filtering and eviction
  counting.
- **18/18 live smoke checks** on Java 25: **9/9** on Paper 26.4.1 native and
  **9/9** on Purpur 26.4 auto PacketEvents. A seeded `block-strikes.yml` with two
  active entries and one expired entry was used to verify `/aps strikes`
  ordering/counts, header totals, expired hiding, invalid-page handling,
  `/aps status` counters, help output, clean shutdown and no plugin exceptions.

## [2.13.0] - 2026-12-28

### Added

- **Bounded escalating-block state** through `anti-bot.max-strike-entries`
  (default 50,000, range 100–1,000,000):
  - the in-memory strike map and `block-strikes.yml` cannot grow without bound
    when attackers use many unique IP guard keys;
  - when the cap is exceeded, the oldest entries are evicted in a batch down to
    roughly 90% of the cap; retained state is persisted/restored across restarts;
  - legacy anti-bot sections without the new key load with the default 50,000.
- Unit coverage for the cap (150 keys with a cap of 100), oldest-entry eviction,
  persistence of retained entries, unbounded-entry legacy config and invalid
  cap validation.

### Notes

- **No packet, frame, pre-zlib, proxy, benchmark, persistence format or
  adaptive-rate logic changed from 2.12.0.** The existing `block-strikes.yml`
  format remains compatible; the cap only changes which entries are retained.
- The cap applies to both native and PacketEvents compatibility runtimes through
  the shared escalation policy.
- The 255/255 payload/rate checks, 48/48 pre-zlib checks, 30/30 live restart
  checks and Paper 26.4.1 benchmark (24/24 runs) remain applicable to the
  unchanged paths.
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar).

### Validation

- **69 unit tests** pass on the final 2.13.0 build.
- The new cap tests verify map size ≤ 100 after 150 unique keys, oldest keys
  start fresh after restart while newest keys retain their strike count, and a
  legacy config without `max-strike-entries` loads with the default.

## [2.12.0] - 2026-12-28

### Added

- **Paper 26.4.1 benchmark profile** in `benchmarks/`:
  - `run-benchmark.js` now accepts `--mc-version`, records the selected client
    package/version and defaults movement load to rotation-only `look` packets on
    26.x. Minecraft 26.x rejects a second position packet in the same tick (even
    on vanilla), so the 1.21.11 profile keeps `position` while 26.x uses `look`.
  - `run.ps1` accepts `-McVersion 26.4.1` and pins/downloads Paper 26.4.1 build 93
    with SHA-256 verification (or accepts `-PaperJar`/`-Java` for a local setup).
  - The isolated `benchmarks/protocol-26/` package pins the test-only
    `@wp2508/minecraft-protocol` 1.69.10 client and its matching data package;
    the 1.21.11 client remains on `minecraft-protocol` 1.68.0.
- Clean-tree baseline results for Paper 26.4.1 / Java 25 / AegisPacketShield
  2.12.0: `benchmarks/results/2026-12-28-paper-26.4.1/report.md` and
  `results.json`.

### Notes

- **No protection runtime logic changed from 2.11.0.** The 67 unit tests and the
  prior 26.x functional/pre-zlib/persistence evidence remain applicable.
- **24/24 benchmark runs completed, 0 failed** (3 rounds × 2 labels × 4 scenarios).
  Clean worktree at benchmark metadata commit `3e38954`.
- On Paper 26.4.1: legitimate load kept 8/8 clients online with 0 disconnects;
  under a 500 movement-packets/s (look) flood Aegis disconnected 8/8 clients,
  reduced packets written to 760 vs 10,240, CPU to 23.1% vs 56.1% and tick p95 to
  3.82 ms vs 4.47 ms. A 2,000-connection handshake flood closed 1,345 connections
  before grace vs 0, at 65.4% CPU vs 62.7% and TPS ≈20. The single ~75 ms
  packet-flood tick matches the mass-disconnect control (72.9 ms Aegis / 70.2 ms
  vanilla), not inspection cost.
- LPX AntiPacketExploit was not run (paid resource, no licensed jar). The
  benchmark accepts a licensed jar via `--lpx-jar` / `run.ps1 -LpxJar`.

### Validation

- **67 unit tests** pass on the final 2.12.0 build.
- **24/24 benchmark runs** on Paper 26.4.1 build 93, Java 25.0.5.1, with the
  final Aegis 2.12.0 jar; no LPX comparator.
- Prior final-build evidence remains: 255/255 26.x payload/rate checks,
  48/48 pre-zlib checks, and 30/30 persistent-strike restart checks.

## [2.11.0] - 2026-12-28

### Added

- **Persistent escalating-block strike history.** Escalating auto-block strikes are saved to
  `plugins/AegisPacketShield/block-strikes.yml` and restored at runtime startup, so repeat offenders
  keep their escalated block durations across server restarts.
  - Writes use an atomic temp-file replace, run only from the maintenance task (every 30 seconds)
    and clean shutdown, never from a Netty packet thread.
  - Only strikes inside `anti-bot.block-memory-seconds` are persisted; stale entries are ignored on
    load and rewritten during maintenance. Manual `/aps unbanip` / `api.unblockIp(...)` still forgets
    the strike history.
  - The file stores IP guard keys and strike timestamps, not player names, chat, commands or other
    player content.
  - Both the native Netty runtime and the PacketEvents compatibility runtime use the same persistent
    policy implementation.

### Changed

- **67 unit tests** now cover strike persistence, expiry and malformed-file handling in addition to
  the existing escalation, throttling and protocol checks.
- README, Modrinth copy, security policy and 26.x validation notes describe the persistent file and
  its flush/crash semantics.

### Notes

- **No packet, frame, pre-zlib, proxy, API or adaptive-rate logic changed from 2.10.1.** The
  earlier 255-check payload/rate and 48-check pre-zlib results remain applicable to the unchanged
  protection paths.
- A hard crash before the next maintenance or clean-shutdown flush can lose the newest strike
  update; a clean restart preserves it.
- LPX AntiPacketExploit remains unrun (paid resource, no licensed jar); the benchmark baseline
  remains the 2.7.0 Paper 1.21.11 report.

### Validation

- **67 unit tests** pass on the final 2.11.0 build.
- **30/30 live restart checks** on Java 25.0.5.1 — **15/15** on Paper 26.4.1 native and **15/15**
  on Purpur 26.4 with PacketEvents 2.15.1.
- With a 1-second base auto-block and `block-on-packet-violation: true`, real
  `rename-item-length` exploits produced **1 s → 2 s** auto-blocks; after a clean server restart the
  next exploit produced **4 s**, continuing from the persisted strike count. `block-strikes.yml`
  contained 2 strikes after the first shutdown and 3 after the second; both servers stopped cleanly
  with no plugin exceptions.

## [2.10.1] - 2026-12-28

### Changed

- Added live **pre-zlib guard validation on Minecraft 26.x**:
  - Paper 26.4.1 build 93 (native), Folia 26.3 build 31 (native), Purpur 26.4
    build 2667 (auto PacketEvents) and Spigot 26.3 build 4666 (auto PacketEvents)
    each passed **12/12** checks (**48/48** total).
  - A raw client frame sent after a real protocol join tested a 10,000,000-byte
    decompression bomb compressed to 9,738 bytes (`decompressed-frame-size`), a
    600,000-byte compressed body (`compressed-frame-size`) and a malformed
    VarInt header (`compression-header`).
  - Every run confirmed API `frameViolations` increased by 3, payload violations
    were unchanged, no IP was auto-blocked, the server stopped cleanly and no
    plugin exceptions occurred.
- Documentation, security policy and Modrinth copy now describe the pre-zlib
  validation alongside the 2.10.0 payload/rate matrix.

### Notes

- **No runtime or protection logic changed from 2.10.0.** The 65 unit tests and
  the 15-run, 255-check payload/rate result on 2.10.0 remain applicable; the
  2.10.1 jar differs only in release metadata.
- PacketEvents 2.15.1 supports the selected pre-zlib compatibility versions
  (Purpur 26.4, Spigot 26.3). Its 26.4.1 limitation remains as documented in
  2.10.0.
- LPX AntiPacketExploit was not run; no licensed jar is available. The benchmark
  baseline remains the 2.7.0 Paper 1.21.11 report.

### Validation

- **65 unit tests** pass on the final 2.10.1 build.
- **48/48 pre-zlib checks** passed across four fresh 26.x servers, each 12/12,
  on Java 25.0.5.1+2.
- The 2.10.1 artifact was tested directly; server hashes and the raw-frame
  method are recorded in `docs/26x-validation.md`.

## [2.10.0] - 2026-12-28

### Changed

- **Expanded 26.x compatibility-core validation** with PacketEvents 2.15.1 and
  `runtime-mode: auto` (which selected the compatibility runtime on both cores):
  - **Purpur**: 26.2 build 2633, 26.3 build 2662, 26.4 build 2667 and 26.4.1 build 2669
    each passed 17/17 checks;
  - **Spigot**: 26.2 build 4648, 26.3 build 4666 and 26.4.1 build 4682 each passed
    17/17 checks. Official Spigot BuildTools resolves both `--rev 26.4` and
    `--rev 26.4.1` to the same 26.4.1 artifact, so no distinct Spigot 26.4 build
    exists to test.
- Documentation, plugin/config metadata and the Modrinth compatibility matrix now
  describe the expanded native and compatibility coverage.

### Notes

- **No runtime or protection logic changed from 2.9.0.** The 65 unit tests, the 26.x
  packet-accessor fixes and the earlier benchmark evidence remain applicable.
- PacketEvents 2.15.1 logs that Minecraft 26.4.1 is unsupported (the newest version it
  lists is 26.4). The 26.4.1 compatibility runs on Paper, Purpur and Spigot passed
  17/17 but are recorded as observations, not supported claims, until PacketEvents
  adds 26.4.1.
- No Folia 26.4/26.4.1 build was published; other Bukkit-based forks were not
  individually tested.
- LPX AntiPacketExploit remains unrun because it is a paid resource and no licensed
  jar is available. The benchmark baseline remains the 2.7.0 Paper 1.21.11 report.

### Validation

- **65 unit tests** pass on the final 2.10.0 build.
- **15 live runs passed 17/17 (255/255 checks)**: six native Paper/Folia runs, two
  forced PacketEvents runs on Paper, four Purpur auto-compatibility runs and three
  Spigot auto-compatibility runs, all on Java 25.0.5.1.
- Of these, **12 runs (204 checks)** are in configurations supported by PacketEvents
  2.15.1; the remaining **3 runs (51 checks)** are 26.4.1 compatibility observations
  where PacketEvents reports the version unsupported.
- Each run exercised a real protocol join, six payload families (rename-item,
  book-pages, book-total-length, container-click-slots, custom-payload-length,
  custom-brand-length), two rate families (command-suggestions, movement), the
  expected API `recentViolations(1)` check, final API `payload=6` / `packetRate=2`,
  zero auto-blocks, clean stop and no plugin exceptions.

## [2.9.0] - 2026-12-28

### Fixed

- **Paper/Folia 26.x packet inspection after Mojang accessor changes.**
  - `ServerboundCommandSuggestionPacket` now reads the command via `command()`, with legacy
    `getCommand()` still supported. Previously the inspection failed open with a
    `Method not found ... #getCommand()` warning on 26.4.1.
  - `ServerboundSignUpdatePacket` accepts the new list-returning `lines()` accessor as well as the
    legacy `getLines()` array.
  - `ServerboundContainerClickPacket` reads `changedSlots()`, with legacy `getChangedSlots()`
    still supported, so the changed-slot limit is enforced again on 26.x.
- Added unit tests covering both legacy and 26.x accessor variants for command suggestions, sign
  updates and container clicks.

### Changed

- Expanded 26.2–26.4.1 live validation from the 2.8.0 14-check join/rename smoke suite to a
  **17-check payload/rate suite** on each server. The six payload families are rename-item,
  book-pages, book-total-length, container-click-slots, custom-payload-length and
  custom-brand-length; the two rate families are command-suggestions and movement.
- Updated README, Modrinth copy, security policy and plugin/config metadata for the 2.9.0 release.
  New per-release evidence is in `docs/26x-validation.md`.

### Notes

- **No other protection runtime logic changed from 2.8.0/2.7.0/2.6.0.** The 2.9.0 jar differs in
  the three packet-accessor fixes and version metadata.
- PacketEvents 2.15.1 forced onto Paper 26.4 passed the full 17/17 compatibility suite. PacketEvents
  2.15.1 itself reports 26.4.1 as unsupported, so the 26.4.1 compatibility-runtime result is
  recorded as an observation, not a supported configuration.
- Spigot/Purpur/Bukkit 26.2+ and Folia 26.4/26.4.1 were not tested; no Folia 26.4 build exists.
- The committed performance baseline remains the 2.7.0 Paper 1.21.11 report; no new benchmark
  claims are made for 2.9.0.

### Validation

- **65 unit tests** pass on the final 2.9.0 build.
- **102/102 checks** across six fresh servers on Java **25.0.5.1**, each **17/17**:
  - Paper 26.2 build 135, 26.3 build 278, 26.4 build 71, 26.4.1 build 93;
  - Folia 26.2 build 7, 26.3 build 31.
- Every exploit started with a real protocol join and ended with the client kicked for the expected
  check, confirmed through the public API's `recentViolations(1)`; API counters ended at
  `payload=6` and `packetRate=2`, zero auto-blocks, clean stop and no plugin exceptions.
- **17/17** on Paper 26.4 with PacketEvents 2.15.1 forced (`packetevents-compat`). The same probe
  passed 17/17 on Paper 26.4.1, where PacketEvents logs its own unsupported-version warning.

## [2.8.0] - 2026-12-28

### Changed

- **Expanded supported/validated matrix for Minecraft 26.2–26.4.1.** Live compatibility
  validation now covers:
  - Paper **26.2** (build 135), **26.3** (build 278), **26.4** (build 71) and **26.4.1** (build 93);
  - Folia **26.2** (build 7) and **26.3** (build 31); no Folia 26.4/26.4.1 build exists.
- Documentation, plugin metadata and Modrinth version coverage now list 26.2, 26.3, 26.4 and
  26.4.1; the compatibility matrix and honest limitations distinguish native join/exploit coverage
  from the broader multi-family payload suite, which remains validated through 26.1.2.
- Removed the obsolete "26.2–26.4 outside the live matrix / Paper 26.4 smoke-only" caveats and
  clarified that 26.2+ validation used `@wp2508/minecraft-protocol` 1.69.10 as a test-only offline
  client (not bundled).
- Documentation converted `26.1.2`-specific product descriptions to `26.x` where the supported
  platform is described, while keeping per-version validation details explicit.

### Notes

- **No protection runtime logic changed from 2.7.0/2.6.0.** The 2.8.0 jar differs in version
  metadata and bundled config header; the 62 unit tests and earlier functional/proxy/benchmark
  evidence remain applicable.
- The 26.2+ live checks cover startup/native Netty runtime, API service state, `/aps status`,
  API block/unblock, status ping through connection/frame guard, real protocol join, an accepted
  normal position packet, rejection/kick for an oversized `rename-item-length` payload with API
  `payload=1`, clean stop and no plugin exceptions.
- Spigot/Purpur/Bukkit compatibility on 26.2+ was not tested. Folia 26.4 was not available.
- The committed benchmark baseline remains the 2.7.0 Paper 1.21.11 report; no performance changes
  are claimed in 2.8.0.

### Validation

- **62 unit tests** pass on the final 2.8.0 build.
- Six fresh servers on **Java 25.0.5.1**, each **14/14** checks (**84/84** total):
  - Paper 26.2 build 135: 14/14;
  - Paper 26.3 build 278: 14/14;
  - Paper 26.4 build 71: 14/14;
  - Paper 26.4.1 build 93: 14/14;
  - Folia 26.2 build 7: 14/14;
  - Folia 26.3 build 31: 14/14.
- Real joins and `rename-item-length` rejection were observed on all six servers, with API
  `payload=1` after each exploit and no plugin exceptions.

## [2.7.0] - 2026-12-28

### Added

- **Reproducible Paper benchmark suite** under `benchmarks/`:
  - `run-benchmark.js` starts a fresh isolated Paper server for every
    label/scenario/round, drives real protocol or raw TCP load, and records
    load outcomes plus server JVM tick, TPS, heap, CPU and GC metrics;
  - `run.ps1` downloads and SHA-256-verifies the pinned Paper 1.21.11 build 133,
    resolves the Aegis jar, installs the pinned Node load generator and runs the
    suite;
  - `probe/BenchmarkProbe.java` / `BenchmarkProbe.jar` is a plugin-independent
    probe loaded in vanilla, Aegis and optional LPX runs;
  - `benchmarks/package-lock.json` pins `minecraft-protocol` 1.68.0;
  - committed baseline results in `benchmarks/results/2026-12-28-paper-1.21.11/`
    with `report.md` and raw `results.json`.
- Scenarios: `legit_load`, `packet_flood`, `mass_disconnect` (Paper cleanup
  control) and `handshake_flood`.
- **Legal LPX comparator path**: the harness accepts a licensed official LPX
  AntiPacketExploit jar via `--lpx-jar` / `run.ps1 -LpxJar`, records its
  SHA-256 and adds an LPX column. LPX is a paid BuiltByBit resource; the
  repository neither downloads, decompiles nor redistributes it.

### Notes

- **No protection runtime logic changed from 2.6.0.** The 2.7.0 jar differs in
  version metadata/config text; the 62 unit tests and 2.6.0 functional/proxy
  suites remain the applicable protection-behavior coverage. The benchmark
  additionally exercises 2.7.0 under load.
- LPX comparison is documented as unavailable in the committed baseline because
  no licensed jar was available; see the report's comparator-status section.
- The benchmark measures Paper only. It does not claim Folia/Spigot or untested
  Paper versions are covered by these performance numbers.

### Validation

- **62 unit tests** pass on the final 2.7.0 build.
- **24/24 benchmark runs** completed with 0 failures: 3 fresh-server rounds × 2
  labels (`vanilla`, `aegis`) × 4 scenarios on Paper 1.21.11 build 133, Java 21,
  i5-12400F (12 logical processors), 32 GiB RAM, `-Xms1G -Xmx2G`. Metadata was
  captured from a clean tree at commit `96b4d70a239da6c14a007da42c197dafcdd621dc`;
  Aegis jar SHA-256 `0fa5f6ddc2be1e82eede1df86c807f1016bff23588d8939cdd784f34c4c0bb9a`.
- Baseline medians (full min–max and GC data in the report):
  - **Legitimate load** (8 clients × 20 packets/s for 10 s): both 8/8 online and
    0 disconnected; Aegis tick avg 2.41 ms / p95 4.34 ms vs vanilla 2.60 ms /
    4.54 ms; no ticks over 50 ms in either. Differences are within noise on this
    shared-host run.
  - **Packet flood** (8 clients × 500 packets/s for 4 s): Aegis disconnected 8/8
    and the load generator could write 1,490 packets vs vanilla's 10,280 with no
    disconnects; Aegis CPU 47.6% vs vanilla 81.0% of one core; p95 5.40 ms vs
    4.90 ms. The one-off tick max (~682 ms on Aegis vs ~6 ms on vanilla) is Paper's
    mass-disconnect cleanup: the **mass disconnect control** with no violations
    showed tick max 687.9 ms on vanilla and 646.6 ms on Aegis.
  - **Handshake flood** (2,000 raw connections from unique sources): Aegis closed
    1,337 before the 150 ms grace point (66.9%), leaving 663 open; vanilla closed
    0 and kept 2,000 open. Aegis tick avg 1.02 ms / p95 2.37 ms (vanilla 0.98 /
    1.47 ms), TPS ≈20 for both, CPU 69.3% vs 60.4% (rejection costs more CPU per
    attempt than accept-and-hold).
- **LPX AntiPacketExploit comparison was not run**: the official product is a
  paid resource and no licensed jar was available. The harness supports
  `--lpx-jar` and will record the licensed jar's SHA-256 and add LPX rows.

## [2.6.0] - 2026-12-28

### Added

- **Proxy-aware real client identity** behind Velocity/BungeeCord forwarding in both runtimes. When
  `connection-guard.behind-proxy` and `proxy.use-forwarded-address` are enabled, the server-forwarded
  client IP is adopted for logged-in players and used as the guard key for blocklist enforcement,
  per-IP session limits, packet/frame-violation auto-blocks, `/aps banip`/API eviction, alerts,
  violation history and debug logs.
- New `proxy` config section:
  - `use-forwarded-address` (default `true`);
  - `trusted-proxies` (list of IPv4/IPv6 addresses or CIDR ranges; default `[]` means any peer).
  Configs created before 2.6.0 without the section load with these defaults. Forwarding is ignored
  when the TCP peer is not trusted or the forwarded address equals the proxy peer.
- `IpRange` IPv4/IPv6 CIDR parser and `ProxyAddressResolver`, a pure helper shared by both runtimes
  for trusted-peer checks, distinct-address comparison and IPv6 bucket-prefix handling.
- **Login-time proxy gate** (`PlayerLoginEvent`): blocklist denials and per-IP session-limit denials
  are applied before the player enters the world where the Netty session is reachable; a
  session-independent pre-check covers Folia's login stage, with an atomic reservation and a
  next-region-tick join fallback.
- Per-IP concurrent session limiting for forwarded clients reuses
  `connection-guard.max-connections-per-ip` and `connection-guard.whitelist`; blacklist still has
  priority.
- Public API additions: `AegisPacketShieldApi#proxyStatus()` and the immutable `ProxyStatus` record
  (`behindProxy`, `useForwardedAddress`, `trustedProxyRules`, `resolvedAddresses`, `joinDenials`).
- `/aps status` now shows proxy mode, forwarded-IP state, trusted-rule count, resolved sessions and
  join denials. New `proxy-limit-kick` message; `banip-proxy-warning` now explains forwarded client
  IPs instead of claiming all IPs are the proxy.
- Unit tests for IPv4/IPv6 exact/CIDR ranges, hostname/malformed-CIDR rejection, trusted-peer
  resolution, privileged-address grouping, proxy defaults/validation and `ProxyStatus`.

### Changed

- Proxy session auto-blocking for packet/frame violations now requires either a directly tracked
  client or a resolved forwarded client IP that is not connection-whitelisted.
- README, `docs/API.md`, `SECURITY.md`, `modrinth.md`, config comments and banner assets updated for
  2.6.0.

### Validation

- **62 unit tests** pass on the final build.
- **127/127 proxy checks** across five live runs with Velocity 3.5.1 and Minecraft 1.21.11:
  - Paper 1.21.11 native + Velocity modern forwarding: **29/29**;
  - Folia 1.21.11 native + Velocity modern forwarding: **29/29**;
  - Paper 1.21.11 forced to PacketEvents compatibility (2.15.1) + Velocity modern forwarding: **29/29**;
  - Paper 1.21.11 native + Velocity legacy/BungeeCord-compatible forwarding: **24/24**;
  - Paper 1.21.11 native + Velocity modern forwarding with a `trusted-proxies` peer mismatch: **16/16**.
- Live checks covered real forwarded-IP visibility in `Player#getAddress()`/join logs, per-IP session
  limits on distinct forwarded loopback addresses, `/aps banip` eviction of only the matching client,
  blocklist denial at login, packet-exploit auto-blocking of the forwarded IP, `proxyStatus()` and
  `/aps status`, untrusted-peer forwarding rejection, clean proxy/backend shutdown and no plugin
  exceptions.
- A Folia-specific NPE triggered by kicking during `PlayerJoinEvent` was found during validation and
  fixed by moving proxy denials to `PlayerLoginEvent` with a next-tick fallback; the Folia suite then
  passed 29/29 with no region failure.

### Notes

- Proxy support relies on the server's forwarding implementation and starts at login. The plugin
  does not parse Velocity/BungeeCord handshakes itself. Velocity modern forwarding is HMAC-verified
  by Paper; BungeeCord legacy forwarding is unsigned, so firewall the backend and configure
  `proxy.trusted-proxies`. An empty list trusts any TCP peer as a forwarding source.
- Pre-login admission, per-IP handshake limits, attack mode and panic remain on the proxy/host while
  `behind-proxy` is enabled. Per-session frame/byte/packet adaptive tightening still works.

## [2.5.0] - 2026-12-28

### Added

- **Adaptive anti-bot rate scaling**, shared by the native Netty and PacketEvents runtimes. Handshake
  rejections by the global bucket add `1` pressure point and frames dropped by the global frame bucket
  add `0.25`. Pressure decays linearly over `anti-bot.recovery-seconds`; the resulting scale moves in 5%
  steps between `min-rate-scale` and `1.0`.
- The adaptive scale reconfigures every IP's handshake bucket and every session's frame, byte,
  total-packet and 34 per-family packet buckets without resetting consumed-token history. New
  `TokenBucket#reconfigure` support swaps limits atomically; hot-path scale reads are lock-free.
- **Escalating auto-blocks**: repeat auto-blocks for the same IP guard key inside
  `anti-bot.block-memory-seconds` multiply the configured base duration by `escalation-multiplier`,
  capped by `max-block-seconds`. Manual `/aps unbanip` and `api.unblockIp` forget the strike history.
- New `anti-bot` config section with safe defaults for configs created before 2.5.0 (a missing section
  loads the defaults; a partial section is validated strictly). `/aps status` now shows anti-bot state,
  current rate scale, tightening count and escalated-block count; staff receive a rate-limited
  `alert-adaptive` notice when tightening begins.
- Public API additions: `AegisPacketShieldApi#antiBotStatus()` and the immutable `AntiBotStatus`
  record (`enabled`, `rateScale`, `adaptiveTightenings`, `escalatedBlocks`).
- Unit tests for adaptive pressure/recovery/quantization, escalating-block policy and memory windows,
  token-bucket reconfiguration without free bursts, config defaults/validation and adaptive per-session
  frame/byte/packet budget scaling.

### Changed

- Frame-rate, byte-rate and packet-rate violation details now report the effective adaptive rate
  (rate scaled by the current multiplier, burst floored at 1) rather than only the static configured
  values.
- README, `modrinth.md`, `SECURITY.md`, `docs/API.md`, config comments and banner assets updated for
  2.5.0.

### Validation

- **49 unit tests** pass on the final build.
- **75/75 live anti-bot checks** across six runs:
  - Paper 1.21.11 native Netty: adaptive **11/11**, escalation **14/14**;
  - Folia 1.21.11 native Netty: adaptive **11/11**, escalation **14/14**;
  - Paper 1.21.11 forced to PacketEvents compatibility with PacketEvents 2.15.1: adaptive **11/11**,
    escalation **14/14**.
- Adaptive runs verified API `antiBotStatus()`, the adaptive alert, `/aps status`, tightening under a
  global handshake burst (scale dropped to 30–35% in these tests) and recovery to 100% after calm
  (~7 seconds with a 6-second test recovery setting).
- Escalation runs verified real auto-block alerts at `2s`, then `6s`, then the `10s` cap, the escalated
  counter reaching `2`, API unban removing the active block and the next auto-block returning to the
  `2s` base duration.
- Every live run stopped cleanly with no plugin exceptions. Existing 2.4.0 API/GUI and earlier
  pre-zlib/payload validation remain in place.

### Notes

- Adaptive anti-bot is pressure-based, not a CAPTCHA or behavioural detector. A reconnect storm can
  temporarily tighten legitimate players; a botnet below global thresholds can still resemble normal
  traffic. Escalation history is in memory and resets on restart or manual unban.

## [2.4.0] - 2026-12-28

### Added

- **Public service API** in `dev.aegisps.api`: `AegisPacketShieldApi`, `AegisMetrics`,
  `ViolationRecord` and `BlockedIp`. It is registered with Bukkit's `ServicesManager` (and exposed via
  `AegisPacketShieldPlugin#api()`) and provides runtime mode, active state, counter snapshots,
  newest-first recent violations, active IP blocks, block/unblock/isBlocked control and opening the
  operator history GUI. Methods are safe from async and Folia threads.
- **Bounded recent-violation history** (`ViolationLog`, latest 256 records, newest first) populated by
  both runtimes for packet, frame and compression violations. Records contain content-free metadata
  only (timestamp, player name, IP guard key, check name and detail).
- **`/aps gui` operator menu** (permission `aegisps.command.status`) with paginated **Recent
  violations** and **Blocked IPs** views, a view toggle, refresh, close and a read-only click/drag
  handler. It opens through the player's owning Folia region scheduler on Folia.
- `help-gui` in `messages.yml` and API reference documentation in `docs/API.md`.
- Unit tests for violation-history ordering, capacity trimming, null handling and non-positive limits.

### Validation

- **34 unit tests** pass.
- Observability suite on Paper 1.21.11 and Folia 1.21.11: **11/11** on each. It verified API service
  registration, runtime mode, live metrics, a real `rename-item-length` violation in the history,
  `blockIp`/`isBlocked`/`blockedIps`/`unblockIp`, GUI opening via `open_window`, and a `window_click`
  on the view toggle producing a re-render. Both servers stopped cleanly with no plugin exceptions.
- Prior native, Folia, Spigot and PacketEvents compatibility validation remains valid.

### Notes

- Violation history is in memory only, capped at the latest 256 packet/frame/compression violations and
  is not a replacement for the persistent blocklist or the content-free packet-debug log.
- `blockIp` from the API updates the persistent blocklist immediately but does not kick players
  already online; `/aps banip` remains the command for a block plus immediate kick.
- The GUI is read-only; block changes still use `/aps banip`, `/aps unbanip` or the API.

## [2.3.0] - 2026-12-28

### Added

- **Zero-dependency native runtime on Paper and Folia.** `runtime-mode: auto` now selects native Netty on
  Paper/Folia 1.21.x and 26.x instead of requiring PacketEvents. The native runtime still provides
  pre-pipeline connection admission, pre-zlib validation, frame guard and the 34-family packet guard.
- Cross-version native payload coverage for the client-brand limit. Newer Paper/Folia custom-payload
  records expose `DiscardedPayload.data` as `byte[]` rather than a Netty `ByteBuf`; both layouts are
  validated now, with a regression test.
- Clearer fallback diagnostics: native startup failures report the server core/version and the failure
  reason; missing PacketEvents messages now distinguish native-capable Paper/Folia from compatibility-only
  Spigot/Purpur/Bukkit builds.

### Changed

- Native mode is now named `native-netty` and logs the actual server name/version, for example
  `initialized the native Netty runtime on Folia 1.21.11`.
- Platform selection uses a shared Paper/Folia compatibility check instead of a hard-coded Paper 1.21.1
  check. PacketEvents remains required for the compatibility runtime used on Spigot/Purpur/Bukkit and as
  an optional fallback/forced mode on Paper/Folia.
- Removed hard-coded Paper 1.21.1 wording from native diagnostics and pipeline errors.

### Validation

- **32 unit tests** pass, including byte-array brand payload decoding.
- Native `auto` smoke tests without PacketEvents: **12/12** on Paper 1.21.1, 1.21.4, 1.21.8, 1.21.11 and
  26.1.2, and on Folia 1.21.11 and 26.1.2.
- Native payload probes: **12/12** on Folia 1.21.11 and 26.1.2 (command rate limit, edit-book pages,
  custom-payload length, client-brand length).
- Folia 1.21.11 with PacketEvents installed: **11/11**; native mode was selected and coexisted with the
  installed PacketEvents plugin.
- Spigot 1.21.11 `auto` still selected the PacketEvents compatibility runtime and passed **11/11**.
- Version 2.2.0 decompression-bomb and Folia/Spigot compatibility validation remains valid.

### Notes

- Paper/Folia versions outside the tested list attempt native in `auto` mode and fall back to PacketEvents
  when installed. Spigot, Purpur and other Bukkit-based cores still require PacketEvents.
- Paper 26.4 was only startup-smoke-tested earlier; 26.2–26.4 remain outside the live test matrix.

## [2.2.0] - 2026-12-28

### Added

- **Pre-decompression frame guard for the PacketEvents compatibility runtime.** On Paper/Folia it follows
  Paper's compression event; on Spigot/Bukkit it follows PacketEvents' outbound `SET_COMPRESSION` event.
  The guard is inserted before the vanilla decompressor, validates the compression header, rejects
  compressed payloads above `frame-guard.max-compressed-frame-bytes`, and rejects declared decompressed
  sizes above `frame-guard.max-frame-bytes` before zlib allocates or inflates anything.
- Dedicated compatibility guard/watcher handlers; all handlers and the outbound listener are detached on
  compression disable and plugin deactivation.

### Validation

- **31 unit tests** pass.
- Decompression-bomb suite: **11/11** on Folia 1.21.11, **11/11** on Folia 26.1.2 with Java 25, and
  **11/11** on Spigot 1.21.11. Each run rejected a 1,048,576 B declared-size bomb (1,039 compressed bytes
  on the wire) before zlib, rejected a 524,289 B compressed payload before zlib, and still delivered normal
  compressed traffic to packet guard. Native Paper 1.21.1 passed the same suite **10/10** in 2.1.0.
- Base runtime smoke coverage from 2.1.0 remains: native Paper 1.21.1 **12/12**, Spigot 1.21.11 **13/13**,
  Folia 1.21.11 **13/13**, Folia 26.1.2 **13/13**; clean stop and no plugin exceptions.

### Notes

- Folia still uses the PacketEvents compatibility runtime and requires PacketEvents 2.15.1+. Pre-zlib
  detection depends on the Paper compression event or PacketEvents' outbound compression event; on custom
  forks that change both, the post-decompression guard remains active.
- Zero-dependency native coverage beyond Paper 1.21.1, native Folia, operator API/GUI, proxy modules and
  reproducible comparative benchmarks remain the next milestones.

## [2.1.0] - 2026-12-28

### Added

- **Folia support** through the PacketEvents compatibility runtime. Scheduler calls now go through a
  Folia-aware facade: async maintenance uses the async scheduler, global alerts use the global region
  scheduler, and player kicks/bypass refreshes use the owning entity scheduler. `folia-supported` is now `true`.
- **Pre-decompression frame guard** in the native Paper 1.21.1 runtime. When compression is negotiated,
  a handler is installed before Paper's zlib decompressor. It validates the compression header, rejects
  compressed payloads above `frame-guard.max-compressed-frame-bytes`, and rejects frames declaring a
  decompressed size above `frame-guard.max-frame-bytes` before zlib allocates or inflates anything.
- New config key `frame-guard.max-compressed-frame-bytes` (default `524288`, range 64..2097152).
  A 2.0.0 config without this key keeps loading and falls back to `max-frame-bytes`.
- Regression tests for compression headers and limits: single/multi-byte VarInts, exact limits,
  declared-size and compressed-size overflow, uncompressed frames under a compression header,
  malformed/truncated/overflowing VarInts.

### Changed

- Scheduler calls in native, compatibility, alert and command paths now use the shared scheduler facade.
- License changed from MIT to the Source-Available Proprietary License (All Rights Reserved).
  The source remains publicly viewable; copying, modification, and redistribution now require
  prior written permission. Releases published before this change remain under MIT for those
  releases.

### Validation

- **31 unit tests** pass.
- Native Paper 1.21.1 smoke test: **12/12** checks.
- Decompression-bomb suite on Paper 1.21.1: **10/10** checks. A 1,048,576 B declared-size frame with only
  1,039 compressed bytes was rejected before zlib (`decompressed-frame-size`); a 524,289 B compressed payload
  was rejected before zlib (`compressed-frame-size`); normal compressed traffic still reached packet guard.
- Spigot 1.21.11 smoke test: **13/13** checks (compatibility runtime regression).
- Folia 1.21.11 smoke test: **13/13** checks; Folia 26.1.2 with Java 25: **13/13** checks.
- Historical 2.0.0 validation remains recorded below.

### Notes

- Folia uses the PacketEvents compatibility runtime and requires PacketEvents 2.15.1+. The native
  pre-decompression guard is currently Paper 1.21.1-only; compatibility runtimes enforce frame policy after
  decompression. Extending the pre-zlib Netty layer to Folia and other versions is the next hardening step.

## [2.0.0] - 2026-12-27

### Added

- **PacketEvents compatibility runtime** for Paper, Purpur, Spigot and Bukkit-based servers on Minecraft 1.21.x and 26.1.2
  (installed PacketEvents 2.15.1+ required). Native Paper 1.21.1 remains available without any dependency.
- `runtime-mode` config option: `auto`, `native`, or `packetevents`. `auto` selects native on Paper 1.21.1
  and PacketEvents everywhere else; native failure on Paper falls back to PacketEvents when available.
- Cross-platform legacy-chat message converter for the compatibility runtime, so the same English
  `messages.yml` works on Spigot/Bukkit without Adventure.
- Compatibility packet rules using PacketEvents wrappers: 34 packet-family limits, payload checks for chat,
  commands, tab-complete, books, signs, command blocks, custom payloads/client brand, container clicks, and
  blocked custom channels.
- `softdepend: [packetevents]` and fail-closed startup message when PacketEvents is missing.

### Validation

- Native Paper 1.21.1 smoke test: **11/11** checks passed after the runtime split.
- PacketEvents compatibility smoke tests: **12/12** on Paper 1.21.1 (forced), Paper 1.21.4, Paper 1.21.8,
  Paper 1.21.11, Spigot 1.21.1 and Spigot 1.21.11.
- PacketEvents payload validation suite: **10/10** on Paper 1.21.11 and **10/10** on Spigot 1.21.11.
- 24 unit tests continue to pass.
- Post-release validation: Paper 26.1.2 and Spigot 26.1.2 each passed **12/12** smoke checks and
  **10/10** payload checks with Java 25 and PacketEvents 2.15.1. Paper 26.4 (Java 25) passed a
  startup/enable smoke test only; live join and payload tests were not possible with the test client.

### Notes

- Compatibility mode admits connections on the first handshake packet instead of before the Minecraft
  pipeline, and payload-check coverage depends on PacketEvents wrapper support. Native Paper 1.21.1 retains
  the pre-pipeline admission and pre-decode frame guard.
- Minecraft 26.1.2 requires Java 25 and PacketEvents 2.15.1. Versions 26.2–26.4 remain outside the live
  test matrix; run a staging test before production use.
- No runtime dependencies are shaded; PacketEvents is installed separately and remains GPL-3.0.

## [1.0.1] - 2026-12-27

First public release, published as **AegisPacketShield** (the working title was AegisGuard).

### Added

- Pre-pipeline connection admission: persistent IP blocklist and whitelist, per-IP connection cap,
  per-IP and global handshake token buckets, IPv6 `/64` grouping, automatic temporary IP blocks,
  overload-triggered attack mode and operator panic mode.
- Frame guard with size, frame-rate and byte-rate limits on decompressed frames before packet
  decoding, plus a server-wide frame budget.
- Packet guard with a global packet budget, 34 per-family rate limits and payload validation for
  chat, commands, tab-complete, item rename, signs, command blocks, books, container clicks and
  custom payloads (including client brand length and blocked channels).
- Commands `/aegisps` (aliases `/aps`, `/ag`), `/aps status`, `/aps reload`, `/aps alerts`,
  `/aps banip`, `/aps unbanip`, `/aps listips`, `/aps debug` and `/aps panic`.
- Persistent staff alert preferences, rate-limited alerts, bounds-checked asynchronous packet debug
  logging, and strict fail-closed config validation.
- English configuration, messages, documentation, and error/log output.
- 24 unit tests, branded icon/banner/gallery assets, asset generator, GitHub Actions CI,
  `SECURITY.md`, `CHANGELOG.md` and a dedicated Modrinth description.

### Fixed during security validation

- **Nested serverbound packet classification.** `Class#getSimpleName()` returns only the inner name
  for nested packet subclasses (for example `StatusOnly` instead of
  `ServerboundMovePlayerPacket$StatusOnly`), so movement packets were skipped by packet guard and
  the `movement` limit never fired. Packet names are now derived from the binary class name and
  normalized to the outer packet type; all four movement subclasses are covered by regression tests.
- **Client brand length limit.** Paper 1.21.1 decodes every serverbound `custom_payload` as
  `DiscardedPayload`, so the `BrandPayload` branch was unreachable and `custom-payload-brand-chars`
  had no effect. The brand length is now decoded from the payload buffer as a Minecraft string
  (VarInt byte length + UTF-8) without moving its indices; ASCII, multibyte UTF-8 and malformed
  buffers are unit tested.

### Validation

- Live Paper 1.21.1 build 133 red-team run: **28/28** network checks and **23/23** in-game protocol
  checks passed after the fixes. Details are in [README.md](README.md#security-validation).
- Temporary test server, attack scripts and test worlds were removed after validation and are not
  part of this repository.

## [1.0.0] - 2026-12-27

- Initial private working build (never published). Superseded by 1.0.1.

[2.0.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.0.0
[2.2.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.2.0
[2.3.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.3.0
[2.30.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.30.0
[2.31.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.31.0
[2.29.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.29.0
[2.28.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.28.0
[2.27.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.27.0
[2.26.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.26.0
[2.25.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.25.0
[2.24.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.24.0
[2.23.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.23.0
[2.22.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.22.0
[2.21.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.21.0
[2.20.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.20.0
[2.19.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.19.0
[2.18.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.18.0
[2.17.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.17.0
[2.16.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.16.0
[2.15.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.15.0
[2.14.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.14.0
[2.13.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.13.0
[2.12.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.12.0
[2.11.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.11.0
[2.10.1]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.10.1
[2.10.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.10.0
[2.9.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.9.0
[2.8.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.8.0
[2.7.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.7.0
[2.6.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.6.0
[2.5.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.5.0
[2.4.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.4.0
[2.1.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v2.1.0
[1.0.1]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v1.0.1
[1.0.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v1.0.0
