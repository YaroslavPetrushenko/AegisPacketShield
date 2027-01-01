# AegisPacketShield API

Since **2.4.0**, AegisPacketShield exposes a small public service API for
operator tooling, dashboards and add-ons. It is available in both runtimes
(native Netty on Paper/Folia and PacketEvents compatibility on Spigot,
Purpur and Bukkit-based cores).

The API is read/write for the IP blocklist and read-only for counters and
recent violations. It never exposes raw packet payloads or chat contents.

## Obtaining the API

Recommended: load the service from Bukkit's `ServicesManager`.

```java
AegisPacketShieldApi api = Bukkit.getServicesManager()
        .load(AegisPacketShieldApi.class);
if (api == null || !api.isActive()) {
    // AegisPacketShield is not enabled or failed to start.
}
```

You can also use `AegisPacketShieldPlugin#api()` when you already depend on
the plugin. The service is registered during `onEnable` and unregistered
during `onDisable`.

Add `softdepend: [AegisPacketShield]` to your plugin and check for `null`
before use.

## Methods

| Method | Description |
|---|---|
| `runtimeMode()` | `native-netty`, `packetevents-compat`, or `inactive`. |
| `isActive()` | Whether the protection runtime is currently active. |
| `metrics()` | Immutable `AegisMetrics` snapshot of the `/aps status` counters. |
| `recentViolations(int limit)` | Up to `limit` newest-first `ViolationRecord` entries; non-positive returns an empty list. |
| `blockedIps()` | Active `BlockedIp` entries, oldest first; expired entries are excluded. |
| `blocklistStatus()` | Returns a `BlocklistStatus` summary: active automatic/manual block counts, configured `connection-guard.auto-block.max-entries` and automatic cap evictions since runtime load. Added in 2.17.0. |
| `isBlocked(String ipOrGuardKey)` | Checks an IPv4 address, IPv6 address (grouped by the configured prefix), or an already-normalized guard key. |
| `blockIp(String ipOrGuardKey, Duration duration, String reason)` | Adds or replaces a block and flushes the blocklist immediately. `null`/zero/negative duration means permanent. Returns `true` when the active runtime accepts it. |
| `unblockIp(String ipOrGuardKey)` | Removes a block, clears that key's strike history and flushes immediately. Returns `true` when an active entry existed. |
| `antiBotStatus()` | Returns an `AntiBotStatus` snapshot: enabled flag, current adaptive rate scale in `(0, 1]`, tightenings and escalated blocks. Added in 2.5.0. |
| `builderStatus()` | Returns a `BuilderStatus` snapshot: enabled/auto-detect flags, placement threshold, window/idle seconds, use-item rate multiplier and currently active builder sessions. Added in 2.28.0. |
| `bedrockStatus()` | Returns a `BedrockStatus` snapshot: enabled/Floodgate-detection flags, whether the optional Floodgate API is available, the per-session rate multiplier and currently connected Bedrock-profiled sessions. Added in 2.29.0. |
| `strikes(int limit)` | Up to `limit` active `StrikeInfo` entries ordered by strike count (highest first) then last-offense recency; non-positive returns an empty list. Added in 2.15.0. |
| `strikeStatus()` | Returns a `StrikeStatus` summary: tracked entries, configured `anti-bot.max-strike-entries` and cap evictions since runtime start. Added in 2.15.0. |
| `clearStrikeHistory()` | Clears all active escalating-block strike entries without changing IP blocks, flushes immediately and returns the number removed. Added in 2.19.0. |
| `clearStrikeHistory(String ipOrGuardKey)` | Clears strike history for one IPv4 address or IPv6 address (normalized by the configured prefix to its guard key) without changing its IP block, flushes immediately and returns `true` when an entry was removed. Added in 2.19.0. |
| `proxyStatus()` | Returns a `ProxyStatus` snapshot: behind-proxy flag, forwarded-address setting, trusted-rule count, resolved forwarded sessions and join denials. Added in 2.6.0. |
| `openHistoryGui(Player player)` | Opens the operator GUI on the player's owning thread. Safe from any thread. |

### Threading

All API methods are safe to call from async threads and from Folia region
threads. `openHistoryGui` schedules the actual inventory open on the player's
owning thread. `blockIp`/`unblockIp` update the persistent blocklist and flush
dirty YAML state synchronously before returning, but **do not kick players who are already online**; use
`/aps banip` when a ban must also disconnect matching sessions.
The adaptive controller is read lock-free on every frame; `antiBotStatus()`
reports its current pressure-derived scale without exposing mutable state.
`strikes()` and `strikeStatus()` read the bounded in-memory strike policy under
short per-entry locks and never perform file I/O; they are safe from async and
Folia threads. `builderStatus()` counts active session flags with a short
per-session lock and performs no file I/O. `bedrockStatus()` reads session profile
flags and performs no file I/O. `blocklistStatus()` is a single in-memory pass over the active
blocklist and likewise performs no file I/O. `clearStrikeHistory(...)` clears
the in-memory strike map and synchronously flushes dirty blocklist/strike YAML
state; it never changes active blocks and never kicks players. Read-only
methods never perform file I/O; mutating methods may briefly block the caller
on disk I/O and are safe to call from async/Folia threads.

### Data types

- `AegisMetrics` — immutable snapshot of accepted/rejected connections, frame
  and packet counters, payload/rate violations, item-guard violations and
  decode-policy denials (`itemViolations`, `itemDecodeDenials`, added in
  2.31.0), auto-blocks and attack-mode starts. The pre-2.31.0 16-argument
  constructor remains available with zero values for the two new counters.
- `ViolationRecord` — `timestamp`, `player`, `ipGuardKey`, `check`, `detail`.
  Details are content-free (lengths, counts and check names only).
- `BlockedIp` — `ipGuardKey`, `reason`, `createdAt`, `expiresAt` (null for a
  permanent block).
- `BlocklistStatus` — `activeEntries`, `automaticEntries`, `manualEntries`,
  `maxAutomaticEntries` and `automaticEvictions`. `automaticEntries` plus
  `manualEntries` equals `activeEntries`; only active, unexpired entries are
  counted. `maxAutomaticEntries` is `0` in the inactive snapshot.
  `automaticEvictions` counts automatic entries removed by the cap since the
  runtime loaded the blocklist, including startup trimming; the counter resets
  when the runtime starts, not on `/aps reload`.
- `AntiBotStatus` — `enabled`, `rateScale` (1.0 is 100% of configured budgets),
  `adaptiveTightenings` (relaxed-to-tightened transitions) and `escalatedBlocks`
  (auto-blocks whose duration was lengthened). `rateScalePercent()` returns a
  rounded whole percentage and `tightened()` is true below 1.0. The scale moves
  in 5% steps and recovers to 1.0 after the configured calm period. Manual
  `unblockIp` clears that IP's repeat-offense strike history.
- `BuilderStatus` — `enabled`, `autoDetect`, `placeThreshold`, `windowSeconds`,
  `idleSeconds`, `rateMultiplier` and `activeSessions`. Manual permission holders
  and automatically detected builders are both counted while their session is
  active. The rate relaxation applies only to the per-session `use-item` bucket;
  total-packet, frame, byte, payload and command limits remain enforced.
- `BedrockStatus` — `enabled`, `floodgateDetection`, `floodgateAvailable`,
  `rateMultiplier` and `activeSessions`. Detected Floodgate players and explicit
  `players` names are counted. The multiplier scales per-session frame, byte and
  packet-family budgets (including the builder bucket), not hard payload/command
  limits or pre-login/IP/global admission.
- `StrikeInfo` — `ipGuardKey`, `strikes` (at least 1) and `lastOffense`
  (`Instant`). Only active, unexpired entries are returned.
- `StrikeStatus` — `trackedEntries`, `maxEntries` and `evictions`. `trackedEntries`
  includes all current map entries; `maxEntries` is `0` in the inactive snapshot.
- `ProxyStatus` — `behindProxy`, `useForwardedAddress`, `trustedProxyRules`,
  `resolvedAddresses` (successful session rebinds to a server-forwarded client
  IP) and `joinDenials` (logins rejected by a forwarded-IP block or per-IP
  session limit). `active()` is true only when both `behindProxy` and
  `useForwardedAddress` are enabled. With an empty trusted list,
  `trustedProxyRules` is `0` and any peer is trusted subject to the server's own
  forwarding configuration.
- The in-memory violation history is bounded to the latest **256** records;
  it is not persisted across restarts and does not replace `blocked-ips.yml`.

## Example

```java
AegisPacketShieldApi api = Bukkit.getServicesManager()
        .load(AegisPacketShieldApi.class);
if (api != null && api.isActive()) {
    AegisMetrics metrics = api.metrics();
    AntiBotStatus antiBot = api.antiBotStatus();
    StrikeStatus strikeStatus = api.strikeStatus();
    BlocklistStatus blocklist = api.blocklistStatus();
    ProxyStatus proxy = api.proxyStatus();
    if (proxy.active() && proxy.resolvedAddresses() > 0) {
        // logged-in players behind the proxy are using their forwarded client IP
    }
    if (antiBot.tightened()) {
        // per-IP handshake and per-session frame/packet budgets are currently reduced
    }
    int clearedStrikes = api.clearStrikeHistory();
    long rejected = metrics.connectionsRejected();
    int recent = api.recentViolations(10).size();
    List<StrikeInfo> topStrikes = api.strikes(5);
    if (blocklist.automaticEntries() > blocklist.maxAutomaticEntries() / 2) {
        // automatic blocklist usage is above half of the configured cap
    }

    api.blockIp("203.0.113.7", Duration.ofMinutes(15), "Under packet flood");
    boolean blocked = api.isBlocked("203.0.113.7");
    // Later:
    api.unblockIp("203.0.113.7");
}
```

`blockIp` accepts normal IP literals. IPv6 addresses are grouped using
`connection-guard.ipv6-prefix-length` (default `/64`), the same key used by
the plugin's own commands and blocklist file.

## Operator GUI

`/aps gui` (permission `aegisps.command.status`) opens the same read-only GUI
that `openHistoryGui` uses:

- **Recent violations** — newest first, with player, IP guard key, check,
  detail and timestamp.
- **Blocked IPs** — reason, creation time and expiry.

Use the compass button to switch views, the arrows to page through records,
the emerald to refresh and the barrier to close. All clicks and drags in the
menu are cancelled; player inventories are never modified.

## Versioning

The API was introduced in 2.4.0. `antiBotStatus()` and `AntiBotStatus` were
added in 2.5.0; `proxyStatus()` and `ProxyStatus` were added in 2.6.0;
`strikes(int)`, `strikeStatus()`, `StrikeInfo` and `StrikeStatus` were added in
2.15.0; `blocklistStatus()` and `BlocklistStatus` were added in 2.17.0;
`clearStrikeHistory()` and `clearStrikeHistory(String)` were added in 2.19.0;
`builderStatus()` and `BuilderStatus` were added in 2.28.0;
`bedrockStatus()` and `BedrockStatus` were added in 2.29.0,
with default methods to keep existing implementers source-compatible. The API
follows the plugin's semantic version: additions may appear in minor releases,
and incompatible changes will only be made in a major release.

Behavior note: starting in **2.22.0**, `blockIp`, `unblockIp` and
`clearStrikeHistory` synchronously flush dirty YAML state before returning;
automatic updates remain coalesced for maintenance/shutdown.
