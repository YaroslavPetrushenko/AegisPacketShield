# Minecraft 26.2–26.4.1 live validation

This report records live compatibility validation for **AegisPacketShield 2.9.0**
on Java 25. The 2.9.0 changes are packet-accessor compatibility fixes for
Paper/Folia 26.x plus version metadata.

## Result

**102/102 checks passed** across six fresh native-runtime servers: 17/17 on
each server.

| Server | Build | Protocol | Native runtime | PacketEvents 2.15.1 |
|---|---:|---:|---:|---:|
| Paper 26.2 | 135 | 776 | 17/17 | not tested |
| Paper 26.3 | 278 | 777 | 17/17 | not tested |
| Paper 26.4 | 71 | 778 | 17/17 | 17/17 (forced compat) |
| Paper 26.4.1 | 93 | 779 | 17/17 | 17/17 observed, library unsupported |
| Folia 26.2 | 7 | 776 | 17/17 | not tested |
| Folia 26.3 | 31 | 777 | 17/17 | not tested |

No Folia 26.4/26.4.1 build was published. Spigot/Purpur/Bukkit 26.2+ was not
tested.

The PacketEvents 2.15.1 run on Paper 26.4.1 passed all 17 checks, but
PacketEvents itself logs:

> Your build of PacketEvents does not support the Minecraft version 26.4.1!
> The latest Minecraft version supported by your build of PacketEvents is
> 26.4.0.

That combination is therefore recorded as an observation, not a supported
configuration. PacketEvents 2.15.1 lists 26.4 as supported and passed 17/17 on
Paper 26.4.

## Inputs

- AegisPacketShield 2.9.0 jar SHA-256:
  `22e1621052925406fb863e2c1118b0393976da220c558e3cc4eaba6b35c25cf2`
  (size 249,415 bytes).
- Java: Eclipse Temurin **25.0.5.1+2** (JDK 25).
- Server jars (SHA-256):
  - Paper 26.2 build 135: `ef3dbc68b013deafdbbee3bebf1ba351671ebcda94a8f136809b7532d5ba2fe1`
  - Paper 26.3 build 278: `4f241ca112ac83c862ef6ccb06fa9b6f89a2e65a3ca20d0d3e0ab90815683a80`
  - Paper 26.4 build 71: `78efd34434bddbce82c796b2a5829ecebe1a7ef96260ecb66d380e0da5c69ddd`
  - Paper 26.4.1 build 93: `ba670a4a7c901911a4c54a5ac234c20428db3ea5c50bacb11ca2c5d614f12d5f`
  - Folia 26.2 build 7: `128a634192261cd38bb4a5dc54075018a0f896fd6c6f529e37dca6e99e32b3b3`
  - Folia 26.3 build 31: `c6c4db65d72cad13f3c6b3ebb994298c787db4b71e849ce44153876b349a086e`
- PacketEvents 2.15.1 Spigot jar SHA-256:
  `7574f06ce5bbe2fc6c342c220465eeba4bae95b1aa9765d7ae2c636f370ddd53`
- Test-only offline protocol client: `@wp2508/minecraft-protocol` 1.69.10
  (not bundled with the plugin).
- Validation probe: a temporary Java plugin that loads the public
  `AegisPacketShieldApi` service, logs its runtime state, exposes the latest
  violation record and API counters, and is removed again after validation.

## Per-server method

Each server was started from a clean world and plugin directory with the final
2.9.0 jar and the probe plugin. `online-mode=false`, the server bound to
`127.0.0.1`, compression was enabled with threshold 256, and each exploit used
a fresh protocol client with its own `127.50.x.x` loopback source address.
After a real protocol join, the client sent the probe packet and waited for a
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

All eight final runs passed 17/17. Every exploit client was disconnected and
the newest API violation matched the expected check. The native runs ended
with 150–151 inspected frames, 142–143 inspected packets, `payload=6`,
`packetRate=2` and `blocks=0`; the compatibility runs ended with 150 frames,
93 packets, `payload=6`, `packetRate=2` and `blocks=0`.

## Fixes validated by this round

The expanded probes exposed three Paper/Folia 26.x packet-accessor changes:

- `ServerboundCommandSuggestionPacket`: `getCommand()` became the record
  accessor `command()`. Without the fix, payload inspection logged a
  `Method not found ... #getCommand()` warning and failed open while rate
  limiting stayed active. The command-suggestion rate probe exercised the new
  accessor with no warning.
- `ServerboundSignUpdatePacket`: `getLines()` returning `String[]` became
  `lines()` returning `List<String>`. Both forms are supported and covered by
  unit tests.
- `ServerboundContainerClickPacket`: `getChangedSlots()` became
  `changedSlots()`. The live 65-slot probe now triggers
  `container-click-slots`.

The legacy accessors remain supported for 1.21.x and earlier 26.x builds. The
unit-test suite now has **65 tests**.

## Scope and limitations

- A 2.8.0 run on the same six servers passed 84/84 checks using a smaller
  14-check startup/API/join/rename set. 2.9.0 replaces that result with the
  17-check payload/rate set above.
- Some payload boundaries (chat length, command length, book-page length and
  suggestion length) cannot all be exercised through valid 26.x client
  traffic; those limits and both old/new accessors remain covered by unit
  tests. The live probe deliberately limits itself to payloads that reach the
  plugin through a real protocol login.
- Packet payload validation on Paper/Folia 26.x relies on Mojang-mapped
  server internals through reflection. The three changed accessors above are
  fixed; other future packet classes can still change.
- PacketEvents 2.15.1 compatibility depends on PacketEvents' own protocol
  support. Paper 26.4 is described as supported by 2.15.1 and passed live;
  PacketEvents explicitly reports 26.4.1 unsupported even though the probe
  passed.
- No Folia 26.4/26.4.1 build existed, and Spigot, Purpur and other
  Bukkit-based 26.2+ servers were not tested.
- LPX AntiPacketExploit remains untested in the benchmark suite because it is
  a paid resource and no licensed jar was available. The harness accepts one
  via `--lpx-jar`; no performance superiority claim is made without it.
