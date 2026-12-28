# Minecraft 26.x live validation

This report records live validation for **AegisPacketShield 2.11.0** on Java 25.
2.11.0 adds persistent escalating-block strike history while leaving the
packet/frame/pre-zlib protection paths unchanged from 2.10.1. The report also
keeps the 2.10.1 pre-zlib suite and the 2.10.0 payload/rate matrix, which were
run on their respective final builds.

## Persistent strike history on 2.11.0

**30/30 checks passed** across **2 servers**, each **15/15**, on Java
**25.0.5.1+2** using the final 2.11.0 jar:

| Server | Build | Runtime | Result |
|---|---:|---|---:|
| Paper 26.4.1 | 93 | auto → native-netty | 15/15 |
| Purpur 26.4 | 2667 | auto → packetevents-compat (PacketEvents 2.15.1) | 15/15 |

The test server used a temporary config based on the bundled defaults with
`connection-guard.auto-block.duration-seconds: 1` and
`block-on-packet-violation: true`. A real protocol client joined from a fixed
loopback IP and sent the `rename-item-length` exploit. The harness read the
active block's `createdAt`/`expiresAt` through the public API:

1. First exploit: auto-block duration **1,000 ms** (strike 1); wait for the
   block to expire.
2. Second exploit from the same IP: auto-block duration **2,000 ms** (strike
   2); stop the server cleanly. `block-strikes.yml` contained **2 strikes**.
3. Restart the server from the same data directory; wait for the saved block
   to expire; third exploit from the same IP: auto-block duration **4,000 ms**
   (strike 3); stop cleanly. The file contained **3 strikes**.

Both runs confirmed clean starts/restarts, expected `rename-item-length`
violations, exact API durations, clean exits and no AegisPacketShield
exceptions. The file is written on maintenance/clean shutdown, so a hard crash
before a flush can lose the newest strike update. Expiry, malformed entries and
manual-unban forgetting are covered by unit tests.

## Pre-zlib guard validation on 2.10.1

**48/48 checks passed** across **4 fresh-server runs**, each **12/12**, on Java
**25.0.5.1+2** using the final 2.10.1 jar.

| Server | Build | Runtime selected | Result |
|---|---:|---|---:|
| Paper 26.4.1 | 93 | auto → native-netty | 12/12 |
| Folia 26.3 | 31 | auto → native-netty | 12/12 |
| Purpur 26.4 | 2667 | auto → packetevents-compat | 12/12 |
| Spigot 26.3 | 4666 | auto → packetevents-compat | 12/12 |

Each run connected a real protocol client to a server with compression enabled
(threshold 256). After the probe confirmed the player had joined, the client
wrote a raw framed packet directly to its TCP socket, bypassing the client's
own compressor. The client was kicked and the newest public-API violation was
read with `recentViolations(1)`.

Three hostile frames were used per server:

- **Decompression bomb:** a 10,000,000-byte zero buffer compressed to 9,738
  bytes; the frame declared 10,000,000 decompressed bytes (limit 524,288).
  Rejected before zlib with `decompressed-frame-size`.
- **Oversized compressed frame:** declared decompressed length 300 bytes with
  a 600,000-byte compressed body (limit 524,288). Rejected before zlib with
  `compressed-frame-size`.
- **Malformed compression header:** five continuation VarInt bytes with no
  terminator. Rejected with `compression-header`.

Every run also verified runtime/API state, API `frameViolations` increased by
3, payload violations stayed unchanged, no IP was auto-blocked, the server
stopped cleanly and neither AegisPacketShield nor the probe logged exceptions.
The selected PacketEvents versions (Purpur 26.4 and Spigot 26.3) are within
PacketEvents 2.15.1's supported range.

The 2.10.1 jar differs from 2.10.0 only in release metadata; the 2.10.0
payload/rate evidence follows.

## Payload/rate validation on 2.10.0

**255/255 checks passed** across **15 fresh-server runs**, each **17/17**, on
Java **25.0.5.1+2**.

### Native runtime (6 runs, 102/102)

| Server | Build | Protocol | Runtime | Result |
|---|---:|---:|---|---:|
| Paper 26.2 | 135 | 776 | auto → native-netty | 17/17 |
| Paper 26.3 | 278 | 777 | auto → native-netty | 17/17 |
| Paper 26.4 | 71 | 778 | auto → native-netty | 17/17 |
| Paper 26.4.1 | 93 | 779 | auto → native-netty | 17/17 |
| Folia 26.2 | 7 | 776 | auto → native-netty | 17/17 |
| Folia 26.3 | 31 | 777 | auto → native-netty | 17/17 |

No Folia 26.4/26.4.1 build was published.

### Compatibility runtime with PacketEvents 2.15.1 (9 runs, 153/153)

| Server | Build | Protocol | Runtime selected | PacketEvents support | Result |
|---|---:|---:|---|---|---:|
| Paper 26.4 | 71 | 778 | forced packetevents | 26.4 supported | 17/17 |
| Paper 26.4.1 | 93 | 779 | forced packetevents | 26.4.1 reported unsupported | 17/17 observed* |
| Purpur 26.2 | 2633 | 776 | auto → packetevents-compat | 26.2 supported | 17/17 |
| Purpur 26.3 | 2662 | 777 | auto → packetevents-compat | 26.3 supported | 17/17 |
| Purpur 26.4 | 2667 | 778 | auto → packetevents-compat | 26.4 supported | 17/17 |
| Purpur 26.4.1 | 2669 | 779 | auto → packetevents-compat | 26.4.1 reported unsupported | 17/17 observed* |
| Spigot 26.2 | 4648 | 776 | auto → packetevents-compat | 26.2 supported | 17/17 |
| Spigot 26.3 | 4666 | 777 | auto → packetevents-compat | 26.3 supported | 17/17 |
| Spigot 26.4.1 | 4682 | 779 | auto → packetevents-compat | 26.4.1 reported unsupported | 17/17 observed* |

`*` PacketEvents 2.15.1 logs that it does not support Minecraft 26.4.1 and that
the newest version it supports is 26.4. The three combinations that PacketEvents
does not list as supported still passed the probe suite, but are recorded as
observations, not supported claims, until PacketEvents adds 26.4.1 mappings.

Twelve of the 15 runs (**204 checks**) are in configurations supported by
PacketEvents 2.15.1. The three 26.4.1 compatibility observations account for
**51 checks**.

Spigot jars were built from the official Jenkins BuildTools with JDK 25. Both
`--rev 26.4` and `--rev 26.4.1` resolved to the same `spigot-26.4.1.jar`
artifact, so there is no distinct Spigot 26.4 build to test. Other Bukkit-based
forks were not individually tested.

## Inputs

- AegisPacketShield 2.10.1 jar SHA-256:
  `f2b945a59463641441172267371e04750c43c093df8d1bbbc06b8e1083479c4a`
  (size 249,422 bytes).
- AegisPacketShield 2.11.0 jar SHA-256:
  `de1ca1cb23a872eb163b9bf77fd77747a81e68e80c8304cbc6f4bf2c81e4d894`
  (size 256,198 bytes).
- AegisPacketShield 2.10.0 jar SHA-256:
  `8de81c6540d030e3a0b544aadb3f68bee26a1f314f538b33e2ef18c621c50e18`
  (size 249,416 bytes).
- Java: Eclipse Temurin **25.0.5.1+2** (JDK 25).
- Server jars (SHA-256):
  - Paper 26.2 build 135: `ef3dbc68b013deafdbbee3bebf1ba351671ebcda94a8f136809b7532d5ba2fe1`
  - Paper 26.3 build 278: `4f241ca112ac83c862ef6ccb06fa9b6f89a2e65a3ca20d0d3e0ab90815683a80`
  - Paper 26.4 build 71: `78efd34434bddbce82c796b2a5829ecebe1a7ef96260ecb66d380e0da5c69ddd`
  - Paper 26.4.1 build 93: `ba670a4a7c901911a4c54a5ac234c20428db3ea5c50bacb11ca2c5d614f12d5f`
  - Folia 26.2 build 7: `128a634192261cd38bb4a5dc54075018a0f896fd6c6f529e37dca6e99e32b3b3`
  - Folia 26.3 build 31: `c6c4db65d72cad13f3c6b3ebb994298c787db4b71e849ce44153876b349a086e`
  - Purpur 26.2 build 2633: `41f7c0535c1cec47ede48d25c8d9bd7f053d4dc44f87293e5a007314dbcfc32c`
  - Purpur 26.3 build 2662: `7de4b76859d6611764c250833d5f658166f8a756440c01a27904d2400cf7a1d3`
  - Purpur 26.4 build 2667: `0a0720b1cb2f372c6f4c9019b390e5eb38fbfa30a222c6e79798ccd571733b03`
  - Purpur 26.4.1 build 2669: `4c6e57420e29dde177ce2650f1701d0e7c70a9849c263eff9a9c3f8e1939983d`
  - Spigot 26.2 build 4648: `a880aea1313cc2c29d67a448cba37bb7314195d3c602519374ada35efc0ff4bb`
  - Spigot 26.3 build 4666: `131caf7e2d013c88a14508f856f73939bce2599effc72c8635e1c6d6b65305d0`
  - Spigot 26.4.1 build 4682: `0e63d4b974baeb30238d8db9aecba9249b0d5066e2917359b62575621cb5c8af`
- PacketEvents 2.15.1 Spigot jar SHA-256:
  `7574f06ce5bbe2fc6c342c220465eeba4bae95b1aa9765d7ae2c636f370ddd53`
- Test-only offline protocol client: `@wp2508/minecraft-protocol` 1.69.10
  (not bundled with the plugin).
- Validation probe: a temporary Java plugin that loads the public
  `AegisPacketShieldApi` service, logs its runtime state, exposes the latest
  violation record and API counters, and is removed again after validation.
  The live harness and server jars are temporary and are not part of the
  published plugin.

## Per-server method

Each server was started from a clean world and plugin directory with the final
2.10.0 jar and the probe plugin. `online-mode=false`, the server bound to
`127.0.0.1`, compression was enabled with threshold 256, and each exploit used
a fresh protocol client with its own `127.50.x.x` loopback source address.
After a real protocol join, the client sent one probe packet and waited for a
kick; the harness then queried the public API's newest violation
(`recentViolations(1)`).

The 17 checks were:

1. Probe enabled and the public API service loaded.
2. Runtime mode was the expected `native-netty` or `packetevents-compat`.
3. API reported `active=true`.
4. `rename-item-length`: 65-character item name, limit 64.
5. `book-pages`: 31 pages, limit 30.
6. `book-total-length`: 20 pages of 1,000 characters (20,000 total), limit
   18,000.
7. `container-click-slots`: 65 changed slots, limit 64.
8. `custom-payload-length`: 8,193-byte payload, limit 8,192.
9. `custom-brand-length`: 129-character client brand, limit 128.
10. `packet-rate:command-suggestions`: 40 tab-complete requests, default
    rate 10/s and burst 15.
11. `packet-rate:movement`: 100 look packets, default rate 45/s and burst 70.
12. API `payload` counter increased from 0 to 6.
13. API `packetRate` counter increased from 0 to 2.
14. No IP was auto-blocked by these probes (`blocks=0`).
15. Server stopped with exit code 0.
16. No `AegisPacketShield` errors or exceptions occurred.
17. The probe recorded no errors or exceptions.

All 15 final runs passed 17/17. Every exploit client was disconnected and the
newest API violation matched the expected check. Native runs ended with
150–151 inspected frames, 142–143 inspected packets, `payload=6`,
`packetRate=2` and `blocks=0`; compatibility runs ended with 149–151 frames,
93–94 packets, `payload=6`, `packetRate=2` and `blocks=0`.

## Packet-accessor fixes retained from 2.9.0

The expanded probes in 2.9.0 exposed three Paper/Folia 26.x packet-accessor
changes; these fixes remain in 2.10.0:

- `ServerboundCommandSuggestionPacket`: `getCommand()` became the record
  accessor `command()`. The live command-suggestion rate probe exercises the
  new accessor with no inspection warning.
- `ServerboundSignUpdatePacket`: `getLines()` returning `String[]` became
  `lines()` returning `List<String>`. Both forms are supported and unit-tested.
- `ServerboundContainerClickPacket`: `getChangedSlots()` became
  `changedSlots()`. The live 65-slot probe triggers `container-click-slots`.

The legacy accessors remain supported for 1.21.x and earlier 26.x builds. The
unit-test suite has **65 tests**.

## Structure and jigsaw payload validation on 2.18.0

The final 2.18.0 build passed **12/12** checks on each of three live runs:
Paper 26.4.1 native (Java 25.0.5.1), Purpur 26.4 with PacketEvents 2.15.1
(Java 25.0.5.1) and Paper 1.21.1 native (Java 21), for **36/36** checks total.
The 26.x client was `@wp2508/minecraft-protocol` 1.69.10; the 1.21.1 client was
`minecraft-protocol` 1.68.0. Each client joined in offline mode and wrote real
serverbound `update_structure_block` and `update_jigsaw_block` packets.

With the bundled limits, the smoke also set `structure-metadata-chars: 64` so
the metadata over-limit packet could reach the plugin: the vanilla
`update_structure_block` decoder already rejects metadata above 128 characters,
so a default-limit over-limit packet would never reach AegisPacketShield. This
config override tests the plugin's configurable metadata check directly; the
default remains 128 and is covered by unit tests.

Each run verified:

- valid boundary packets were accepted (structure name 128, metadata 64 in the
  smoke config, jigsaw name/target/pool 128 and final-state 2048);
- six oversized packets were kicked with the expected check in the kick reason:
  structure name 129 (`structure-name-length`), structure metadata 65
  (`structure-metadata-length`), jigsaw name/target/pool 129
  (`jigsaw-name-length`, `jigsaw-target-length`, `jigsaw-pool-length`) and
  jigsaw final-state 2049 (`jigsaw-final-state-length`);
- `/aps status` reported **6 payload violations** and **0 auto-blocks**;
- the runtime mode matched the server (`native-netty` or
  `packetevents-compat`) and the server shut down cleanly with no plugin
  errors.

`PacketInspectorTest` and `CompatPacketRulesTest` cover the native and
PacketEvents validators directly, including legacy/record accessor variants and
config fallback; `SettingsTest` covers the default/range errors.

## Recipe and cookie payload validation on 2.20.0

The final 2.20.0 build passed **8/8** live packet checks on Paper 26.4.1
native and **8/8** on Purpur 26.4 auto-PacketEvents 2.15.1, plus **10/10** on
Paper 1.21.1 native as the legacy-format comparator. Clients were
`@wp2508/minecraft-protocol` 1.69.10 for 26.x and `minecraft-protocol` 1.68.0
for 1.21.1. The smoke config lowered `cookie-payload-bytes` from 5120 to 64 so
an over-limit cookie payload could reach the plugin instead of the vanilla
5120-byte decoder.

On Paper 26.4.1 and Purpur 26.4 each run verified:

- cookie key 129 and cookie payload 65 were kicked with `cookie-key-length`
  and `cookie-payload-length`;
- numeric `craft_recipe_request` and `displayed_recipe` packets (26.x
  `RecipeDisplayId` ids) were accepted, since 26.x no longer sends a string
  recipe id;
- `/aps status` reported 2 payload violations and 0 auto-blocks, and the server
  shut down cleanly without plugin errors.

Paper 1.21.1 additionally verified:

- valid 128-character `ResourceLocation` recipe ids in both `place recipe` and
  `displayed recipe` packets were accepted;
- oversized 129-character recipe ids were kicked with `place-recipe-length` and
  `recipe-book-length`;
- cookie key 129 and payload 65 were kicked with the same checks;
- `/aps status` reported 4 payload violations and 0 auto-blocks, with a clean
  shutdown.

An unsolicited valid cookie boundary packet is disconnected by vanilla with
`multiplayer.disconnect.unexpected_query_response` (the client only answers a
server-issued cookie request), so cookie boundary acceptance at key 128 /
payload 5120 is verified by unit tests. The live runs verify that the plugin
intercepts over-limit cookie packets before the vanilla handler.

`PacketInspectorTest` and `CompatPacketRulesTest` cover recipe/cookie
validators, boundaries, numeric 26.x handling and config fallback;
`SettingsTest` covers defaults and range errors.

## Scope and limitations

- Some payload boundaries (chat length, command length, book-page length and
  suggestion length) cannot all be exercised through valid 26.x client
  traffic; those limits and both old/new accessors remain covered by unit
  tests. The live probe deliberately limits itself to payloads that reach the
  plugin through a real protocol login.
- The payload/rate suite verifies packet inspection and public API state; the
  pre-zlib suite verifies hostile compressed frames before decompression on
  four representative Paper/Folia/Purpur/Spigot 26.x builds. They do not repeat
  the separate connection-flood or proxy validation suites from earlier
  releases on every listed build.
- PacketEvents 2.15.1 compatibility depends on PacketEvents' own protocol
  support. It lists 26.4 as supported and passed 17/17 on Paper 26.4, Purpur
  26.4 and Spigot 26.2/26.3; it explicitly reports 26.4.1 unsupported even
  though the 26.4.1 probes passed.
- No Folia 26.4/26.4.1 build exists. Spigot BuildTools has no distinct 26.4
  artifact (rev 26.4 resolves to 26.4.1). Other Bukkit-based forks were not
  individually tested.
- LPX AntiPacketExploit remains untested in the benchmark suite because it is
  a paid resource and no licensed jar was available. The harness accepts one
  via `--lpx-jar`; no performance superiority claim is made without it.
