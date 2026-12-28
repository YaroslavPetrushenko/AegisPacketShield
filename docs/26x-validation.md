# Minecraft 26.2–26.4.1 live validation

This report records live compatibility validation for **AegisPacketShield 2.8.0**
on Java 25. The 2.8.0 protection runtime is unchanged from 2.7.0/2.6.0.

## Result

**84/84 checks passed** across six fresh servers: 14/14 on each server.

| Server | Build | Protocol | Result |
|---|---:|---:|---|
| Paper 26.2 | 135 | 776 | 14/14 |
| Paper 26.3 | 278 | 777 | 14/14 |
| Paper 26.4 | 71 | 778 | 14/14 |
| Paper 26.4.1 | 93 | 779 | 14/14 |
| Folia 26.2 | 7 | 776 | 14/14 |
| Folia 26.3 | 31 | 777 | 14/14 |

No Folia 26.4/26.4.1 build was published. Spigot/Purpur/Bukkit 26.2+ was not
tested.

## Inputs

- AegisPacketShield 2.8.0 jar SHA-256:
  `fda6dd28beafd72105189037b6586e42ee012de12507dee448e0ea5852b50a48`
- Java: Eclipse Temurin **25.0.5.1+2** (JDK 25).
- Server jars (SHA-256):
  - Paper 26.2 build 135: `ef3dbc68b013deafdbbee3bebf1ba351671ebcda94a8f136809b7532d5ba2fe1`
  - Paper 26.3 build 278: `4f241ca112ac83c862ef6ccb06fa9b6f89a2e65a3ca20d0d3e0ab90815683a80`
  - Paper 26.4 build 71: `78efd34434bddbce82c796b2a5829ecebe1a7ef96260ecb66d380e0da5c69ddd`
  - Paper 26.4.1 build 93: `ba670a4a7c901911a4c54a5ac234c20428db3ea5c50bacb11ca2c5d614f12d5f`
  - Folia 26.2 build 7: `128a634192261cd38bb4a5dc54075018a0f896fd6c6f529e37dca6e99e32b3b3`
  - Folia 26.3 build 31: `c6c4db65d72cad13f3c6b3ebb994298c787db4b71e849ce44153876b349a086e`
- Test-only offline client: `@wp2508/minecraft-protocol` **1.69.10**
  (dependency `@wp2508/minecraft-data` 3.111.9, protocol data through 26.4.1).
  It is not bundled with AegisPacketShield and is used only to drive validation
  logins. Servers ran with `online-mode=false`; no Mojang authentication was used.
- The plugin used its bundled default config; server memory flags were
  `-Xms1G -Xmx2G`. A small test-only `CompatProbe` plugin called the public
  Aegis service API and logged join/leave events.

## Checks per server

1. Paper/Folia starts on Java 25.
2. `CompatProbe` and the `AegisPacketShieldApi` service load with native mode active.
3. `initialized the native Netty runtime` and `enabled in native-netty mode` are logged.
4. API status reports `mode=native-netty active=true` with zero baseline counters.
5. `/aps status` renders, including the proxy/anti-bot lines.
6. API `blockIp` / `unblockIp` updates and clears a blocklist entry.
7. Status ping succeeds and is counted by the connection guard.
8. A real protocol login reaches the server (`joined the game`).
9. A normal client position packet is accepted without a kick.
10. An oversized `name_item` payload (rename length 65 > configured 64) is rejected.
11. The abusive client is kicked with the `rename-item-length` violation.
12. API metrics report `payload=1` after the exploit.
13. The server stops cleanly with exit code 0.
14. No AegisPacketShield or probe plugin exception is logged.

For status ping, the connection guard counted one accepted connection, and the
frame/packet guards inspected the 26.x status traffic (3 frames / 2 packets in
the validations). The rename exploit test exercised the actual 26.x login and
play protocol, not just startup.

## Scope limits

- This validation covers startup, native pipeline, API/status, blocklist,
  status ping, a real join, one normal play packet and one oversized-rename
  exploit. The broader multi-family payload probe corpus remains validated
  through Minecraft 26.1.2, not re-run exhaustively on 26.2+.
- No Folia 26.4/26.4.1 build existed at validation time; Paper 26.4 and 26.4.1
  were validated.
- Spigot, Purpur and other Bukkit-based 26.2+ servers were not tested; their
  compatibility runtime depends on PacketEvents.
- The 2.8.0 protection runtime is identical in logic to 2.7.0/2.6.0; this is a
  validation/documentation release, not a runtime fix.
