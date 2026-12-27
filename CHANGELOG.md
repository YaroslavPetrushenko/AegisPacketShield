# Changelog

All notable changes to AegisPacketShield are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/).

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

[1.0.1]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v1.0.1
[1.0.0]: https://github.com/YaroslavPetrushenko/AegisPacketShield/releases/tag/v1.0.0
