# Changelog

All notable changes to AegisPacketShield are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/).

## [Unreleased]

### Changed

- License changed from MIT to the Source-Available Proprietary License (All Rights Reserved).
  The source remains publicly viewable; copying, modification, and redistribution now require
  prior written permission. Releases published before this change remain under MIT for those
  releases.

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
[1.0.1]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v1.0.1
[1.0.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v1.0.0
