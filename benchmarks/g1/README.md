# G1 item/NBT decoder corpus and event-loop probe

This directory contains the reproducible decoder-cost corpus added with
AegisPacketShield **2.31.0** (comparison gap G1). It is separate from the
general load benchmark in `benchmarks/` and focuses on hostile serverbound
item/NBT packets.

## Files

- `run-corpus.js` — starts a fresh Paper 1.21.1 server with the candidate Aegis
  jar, the test-only probe plugin and real `minecraft-protocol` clients, runs
  two hostile-item waves, stops the server and writes one JSON result file.
- `summarize.js` — renders four JSON runs (`native-guard-on`,
  `native-guard-off`, `compat-guard-on`, `compat-guard-off`) into a Markdown
  report and checks the guard-on agreement.
- `probe/src/dev/aegisps/g1probe/G1LatencyProbe.java` and
  `probe/G1LatencyProbe.jar` — test-only Paper plugin. A daemon sampler thread
  posts a lightweight task to Paper's listener event loop every 2 ms and
  records the round-trip delay; `/g1probe start [label]` and `/g1probe stop`
  produce `G1PROBE_RESULT` JSON. The probe is never shipped in the Aegis jar.
- `probe/plugin.yml` — probe plugin descriptor.
- `../results/2027-01-01-g1/` — committed final-2.31.0 raw JSON files and the
  generated `report.md`.

## Corpus waves

Both waves use an actual offline client join and real serverbound creative-slot
and container-click packets; every client is unique per wave.

1. **`predecode_bytes`** — 24 clients, alternating `set_creative_slot` and
   `window_click`, each sending one 15,021-byte packet containing a
   `minecraft:custom_data` NBT compound with a 5,000-string list. Guard-on uses
   `max-item-packet-bytes: 1024`, so every packet is rejected before item
   decoding with `item-packet-bytes`.
2. **`structural_nbt_depth`** — 12 clients, 4 creative-slot and 8 click
   packets, each sending one 420-byte packet containing
   nested `custom_data` compounds deeper than `max-nbt-depth: 4`. The transport
   packet stays under the raw cap, so guard-on must decode and then reject with
   `item-nbt-depth`; this exercises the post-decode recursive guard.

The server uses `runtime-mode: native` for the native runs and
`runtime-mode: packetevents` with PacketEvents 2.15.1 for the compatibility
runs. Guard-off runs set `packet-guard.item-guard.enabled: false` and otherwise
use the same server, client and packets. The harness **never** loads the
PacketEvents plugin into a native run and never supplies an LPX jar.

## Running

Prerequisites: Java 21, a Paper 1.21.1-133 jar, the candidate Aegis jar,
PacketEvents 2.15.1 for compatibility runs, and a directory containing
`minecraft-protocol@1.68.0` (for example run `npm ci` once in `benchmarks/` and
pass `--client-dir`). The committed probe jar can be used directly; rebuild it
from source with Java 21 against Paper API 1.21.1, Netty 4.1.97, Adventure API
and Bungee chat if needed.

Example for one combination (repeat with `--runtime native|compat` and
`--mode guard-on|guard-off`):

```bash
cd benchmarks/g1
node run-corpus.js \
  --paper /path/to/paper-1.21.1-133.jar \
  --aegis ../../dist/AegisPacketShield-2.31.0.jar \
  --aegis-config ../../src/main/resources/config.yml \
  --probe ./probe/G1LatencyProbe.jar \
  --packetevents-jar /path/to/packetevents-spigot-2.15.1.jar \
  --client-dir ../ \
  --java /path/to/jdk-21/bin/java \
  --runtime native --mode guard-on --port 29795 \
  --out ../results/2027-01-01-g1/native-guard-on.json
```

The `--packetevents-jar` argument is only copied for `--runtime compat`; it is
ignored in native runs. The harness picks a fresh server directory under the OS
temp directory, copies the patched smoke configuration, and stops the server
cleanly after both waves.

After all four combinations:

```bash
node summarize.js --dir ../results/2027-01-01-g1
```

## Agreement and limitations

- Guard-on agreement: all 24 predecode clients must be kicked with
  `item-packet-bytes`, all 12 structural clients with `item-nbt-depth`, and
  guard-on latency must stay within **p99 <= 50 ms** and **max <= 250 ms** for
  both waves on both runtimes. `summarize.js` enforces this.
- Guard-off is a baseline for the same runtime with the item guard disabled;
  it documents the decoder work the guard avoids. It is not a pure vanilla
  Paper baseline because other Aegis guards remain loaded.
- Latency is scheduling round-trip delay on the listener event loop, not
  application throughput. The host is shared and results are host-specific;
  compare medians/p99/max within the same run set, not across machines.
- Synthetic loopback clients are used. No licensed LPX jar was available, so
  this is not an LPX head-to-head benchmark.
- The committed run covers Paper 1.21.1-133, Java 21, native Netty and forced
  PacketEvents 2.15.1. Paper 26.x/Purpur were not rerun for G1; see the main
  release limitations.
