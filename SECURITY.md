# Security Policy

## Supported versions

| Version | Supported server | Status |
|---|---|---|
| 2.2.0 native | Paper 1.21.1 (Java 21) | Supported; pre-zlib guard live-tested |
| 2.2.0 compatibility | Paper/Purpur/Spigot/Bukkit-based 1.21.x and 26.1.2, plus Folia 1.21.11/26.1.2, with PacketEvents 2.15.1+ (Java 21 for 1.21.x, Java 25 for 26.1.2) | Supported; pre-zlib guard live-tested on Paper, Spigot and Folia |
| 2.1.0 | Same compatibility matrix as 2.2.0 | Superseded; pre-zlib guard was native-only |
| 2.0.0 | Paper/Purpur/Spigot/Bukkit 1.21.x and 26.1.2 with PacketEvents 2.15.1+ | Superseded; prior release remains under MIT |
| 1.0.1 | Paper 1.21.1 (Java 21) | Superseded |
| Anything else | Other server versions/loaders, including Folia without PacketEvents and 26.2–26.4 | Not supported |

AegisPacketShield's native runtime relies on Paper 1.21.1's Netty pipeline names and NMS packet
accessors. It refuses to start if the native pipeline hook cannot be installed. Both runtimes now
install a guard before zlib decompression when compression is negotiated; malformed compression
headers and oversized compressed or declared decompressed frames are rejected before decompression.
The compatibility runtime follows Paper/Folia's compression event or PacketEvents' outbound
`SET_COMPRESSION` event on Spigot/Bukkit. The PacketEvents compatibility runtime relies on PacketEvents
2.15.1+ for protocol mapping; a wrapper failure passes that packet through with a rate-limited warning
while rate limits and packet-size limits remain active. On Folia, alerts and player kicks are dispatched
through region/entity schedulers. Missing PacketEvents on a compatibility server fails closed.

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

- Bypasses or crashes of `connection-guard`, `frame-guard` or `packet-guard` on Paper 1.21.1.
- Ways to make the plugin fail open during startup, `/aps reload`, `attack mode`, `panic mode` or
  IP blocking.
- Unbounded memory, disk or CPU growth caused by a remote client through the plugin's own logic.
- Permission bypasses in `/aegisps` / `/aps` commands or alert delivery.
- Injection or leakage through alerts, kick screens, debug logs or persisted files.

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
- Only add IPs you control to `connection-guard.whitelist`; whitelisted addresses bypass connection
  limits and attack mode.
- Leave `auto-block.block-on-packet-violation` off on networks with shared NAT unless you accept
  that innocent players behind the same address may be blocked.
- Review `config.yml` after every update, run `/aps reload` and check `/aps status`.
- Do not expose RCON or the server console; use a strong RCON password and firewall rules if RCON
  is enabled.
- Keep `messages.yml` free of secrets. Debug logs contain player names, IP guard keys and packet
  metadata; delete old files under `plugins/AegisPacketShield/logs/` when no longer needed.
