# Next steps — paused after 2.27.0

**Paused:** 2026-12-28 at the operator's request, after completing **G6** (command and tab-completion content rules) and releasing **2.27.0**.

This file is the durable resume checklist. The full evidence, comparison matrix and acceptance criteria live in [LPX_COMPARISON.md](LPX_COMPARISON.md); do not invent implementation details for LPX beyond its public page and public config. No LPX jar has been supplied. Never download, use or redistribute leaked/mirrored LPX builds.

## Current state

- Latest release: **AegisPacketShield 2.27.0** — `AegisPacketShield-2.27.0.jar`; 107 unit tests; 32/32 command/tab live checks (16/16 Paper 1.21.1 native and 16/16 Paper 1.21.1 forced onto PacketEvents 2.15.1).
- The 2.27.0 release did not re-run 26.x or Purpur. The last 26.x/Purpur checks belong to 2.25.0 (VL/live) and the alert-journal checks to 2.26.0; see the release notes and README for exact scope.
- Delivered comparison gaps:
  - **G5** — persisted alert history, `/aps alerts history [page]`, Discord-compatible webhook, retention/caps and secret-safe logs (2.26.0).
  - **G6** — editable anchored command prefixes and tab-completion prefixes/substrings with bypass and content-free details (2.27.0).
- Goal status: **paused**, not complete. Remaining work is real and listed below.

## Remaining P0 gaps (do these before claiming overall parity)

1. **G1 — item/NBT/Netty decode protection.**
   - Add recursive item/NBT/component structural limits (depth, element counts, items per packet, list/array and profile limits) with fail-closed config validation.
   - Add an explicit item-decoding policy/mode with documented ghosting/creative trade-offs; default must be safe.
   - Build a decoder-cost exploit corpus and measure Netty event-loop latency on Paper and compatibility runtimes.
   - Do not claim NettyCrasher parity from pre-zlib/size limits alone.
2. **G2 — per-check/per-family policy.**
   - Per-family enabled/action, minimum/maximum VL, VL weight, decay/buffer policy, optional operator-configured punish command.
   - Backward-compatible migration from 2.27.0; prove a lag burst still awards one episode.
   - User specifically challenged packet-count VL and prefers episode-based counting or family weights; keep drops as protection and kick as hygiene.
3. **G3 — Printer/Schematica compatibility.**
   - Explicit builder/printer mode with permission, optional automatic detection threshold, idle exit, alert category, public API and strict rate caps while active.
   - Must not become a full rate-limit bypass; synthetic printer burst survives, real floods still drop/kick.
4. **G4 — Geyser/Bedrock profile.**
   - Configurable Geyser/Floodgate-aware budgets/multipliers, diagnostics, safe defaults and docs.
   - No blind bypass; Java attack traffic must remain limited.

## Remaining P1 work

- **G7:** per-family byte-band/period/warning flood conditions and action choice.
- **G8:** window/item/creative anomaly checks (hashed slot/component state, string/index blacklists, creative profiles).
- **G9:** opt-in forensic packet logger — heavy-latency thresholds, selected players/packets, console/file/both, bounded rotation, redaction, optional thread-health snapshots in debug mode only.
- **G10:** handler-exception policy, exception counters and optional debug watchdog/dump; keep fail-closed startup.
- **G11:** optional placement/position bounds (teleport grace, delay, fly) with false-positive controls.
- **G12:** legacy platform track — Java 17 / older Minecraft support, starting with a documented feasibility target and separate builds/modules if needed. Do not claim 1.8+ without live validation.

## Remaining P2 work

- **G13:** optional gameplay-mechanics guards (nether portal, bow velocity, shears, trapdoor/rail redstone, container delay, break-close-inventory).
- **G14:** opt-in outbound item/component stripping.
- **G15:** AxiomPaper and niche fork compatibility profile.
- **G16:** operator conveniences (update notification, `/aps kick <player> <message>`, clear debug logs, hidden-command, external config, optional bStats-equivalent after privacy review).
- **G17:** maturity and independent evidence — release cadence, external reports, licensed LPX head-to-head benchmark only when an operator supplies an official jar.

## Resume procedure

1. Read [LPX_COMPARISON.md](LPX_COMPARISON.md) section 10 and the relevant public-evidence rows before changing code.
2. Pick one P0 gap, implement with strict config validation, tests and docs, bump the version, and run `mvn clean verify`.
3. For behavior changes, run live smoke on Paper native and forced PacketEvents (and Purpur/26.x when the feature changes those paths); record exactly what was and was not retested.
4. Update this file, [CHANGELOG.md](CHANGELOG.md), [README.md](README.md), [SECURITY.md](SECURITY.md), [modrinth.md](modrinth.md) and [LPX_COMPARISON.md](LPX_COMPARISON.md).
5. Commit, tag, push, publish the GitHub release and the Modrinth version; verify CI.
6. Keep the goal paused until the next explicit request to continue (use the goal resume action when asked). Do not mark it complete while G1–G4 and legacy/platform work remain.

## Guardrails

- Never use a leaked or unauthorized LPX jar. A licensed official jar is optional and only for a reproducible benchmark when supplied.
- Do not regress the 2.25.0 episode-based VL (one VL per `episode-seconds`), the 2.26.0 alert/webhook privacy controls, or the 2.27.0 command/tab content-free details.
- Prefer conservative defaults; flag broad rules as false-positive risks. Store no chat/command/book content in logs or alert history.
- Keep public claims evidence-based. Performance/security superiority over LPX remains unproven without a licensed head-to-head test.
