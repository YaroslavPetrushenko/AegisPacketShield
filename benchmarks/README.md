# AegisPacketShield benchmarks

This directory contains a reproducible, self-hosted comparative benchmark for
AegisPacketShield on **Paper 1.21.11**. It runs fresh servers, drives real
Minecraft protocol load and writes both machine-readable results and a Markdown
report.

The benchmark is intentionally conservative about comparisons:

- **Vanilla Paper** is always measured as the baseline.
- **AegisPacketShield** is measured with its bundled default config.
- **LPX AntiPacketExploit** is never downloaded, bundled, decompiled or copied
  from a non-official source. The official product is a paid BuiltByBit resource
  (<https://builtbybit.com/resources/lpx-antipacketexploit.15709/>); pass a
  legally licensed jar with `--lpx-jar` to add an LPX column. If you do not have
  one, the generated report explicitly says LPX was not run.

## Requirements

- Windows with PowerShell 7 (`pwsh`) for `run.ps1`, or any OS with Node.js 20+
  and Java 21 for direct `node run-benchmark.js` use.
- Java 21 on `PATH`, or pass `-Java <path-to-java.exe>` / `--java <path>`.
- Internet access on the first run so Paperclip can download its pinned vanilla
  server dependency. The one-time patched runtime is cached in
  `benchmarks/work/_paper_template/` and reused by later runs.
- `benchmarks/package-lock.json` pins `minecraft-protocol` 1.68.0 for the
  protocol load generator.

`run.ps1` downloads Paper 1.21.11 build 133 from the official PaperMC Fill API
and verifies this SHA-256 before running:

```text
2b1e11c038d4ea44d7932c3bbd00c41b120f7e5b7824dd008fdc4dd18e5e8db1  paper-1.21.11-133.jar
```

## Quick start

```powershell
cd benchmarks
.\run.ps1 -Rounds 3
```

By default this uses the newest `../dist/AegisPacketShield-*.jar`, writes results
to `benchmarks/results/latest/`, and runs:

1. `legit_load`
2. `packet_flood`
3. `mass_disconnect`
4. `handshake_flood`

for `vanilla` and `aegis` labels, three rounds each.

A fully explicit invocation (the one used for the committed results):

```powershell
.\run.ps1 -Rounds 3 `
  -AegisJar ..\dist\AegisPacketShield-2.7.0.jar `
  -OutDir results\2026-12-28-paper-1.21.11 `
  -WorkDir work
```

Direct Node invocation (works on PowerShell, cmd, bash and CI):

```bash
cd benchmarks
npm ci
node run-benchmark.js \
  --paper /path/to/paper-1.21.11-133.jar \
  --aegis /path/to/AegisPacketShield-2.7.0.jar \
  --rounds 3 \
  --out results/2026-12-28-paper-1.21.11
```

## LPX AntiPacketExploit

LPX is a paid resource. This repository does not supply it and the benchmark
does not search for or download third-party mirrors. A licensed operator copy can
be measured without modifying the harness:

```powershell
# Optional overlay directory is copied into each fresh server root before start,
# for example to place an LPX config under plugins/<lpx-folder>/.
.\run.ps1 -Rounds 3 -LpxJar C:\licensed\LPX-AntiPacketExploit.jar `
  -LpxConfig C:\licensed\lpx-overlay
```

or directly:

```bash
node run-benchmark.js --paper paper.jar --aegis aegis.jar \
  --lpx-jar /path/to/LPX-AntiPacketExploit.jar \
  --lpx-config /path/to/overlay \
  --lpx-sha256 <expected-sha256> \
  --rounds 3 --out results/lpx-comparison
```

When `--lpx-jar` is supplied the harness copies the jar into each fresh
`plugins/` directory, records its SHA-256 in `results.json` and adds a `LPX`
column to the report. The jar itself is never committed. It uses LPX's own
default config unless `--lpx-config` overlays files into the server directory.
Validate that LPX's supported server versions and forwarding settings match the
benchmark setup; the harness does not tune LPX for it.

The committed results in `results/2026-12-28-paper-1.21.11/` are a **baseline
report without LPX** because no licensed official jar was available when the
report was generated. This is stated at the top of that report.

## What is measured

Every run starts a fresh server directory and uses the same pinned Paper build,
`-Xms1G -Xmx2G`, and a tiny probe plugin ([`probe/BenchmarkProbe.java`](probe/src/benchmark/BenchmarkProbe.java),
packaged as [`probe/BenchmarkProbe.jar`](probe/BenchmarkProbe.jar)). The probe
plugin is enabled for vanilla, Aegis and any LPX run alike.

The probe uses Paper's `ServerTickEndEvent#getTickDuration()` for per-tick
duration (milliseconds), `Server#getTPS()` plus `getAverageTickTime()` for TPS,
`OperatingSystemMXBean#getProcessCpuTime()` for server JVM CPU consumption, and
runtime memory counters for heap. It writes one structured result line per
measured window. JVM `-Xlog:gc` is also captured and GC pause count/total/max are
parsed into `results.json` and the report.

| Scenario | Load | What it shows |
|---|---|---|
| `legit_load` | 8 offline protocol clients from distinct loopback addresses join (`127.10.0.x`); after 2 s warm-up they send movement at 20/s each for 10 s. | Whether normal play stays healthy: stays online, tick time/CPU/heap near vanilla. |
| `packet_flood` | One throwaway client warms the kick/disconnect path; 8 clients (`127.20.0.x`) join, then each attempts 500 movement packets/s for 4 s. | Whether abusive senders are shed and how the server behaves during the storm. |
| `mass_disconnect` | 8 clients (`127.40.0.x`) join, then all disconnect together with no violation. | Paper's own mass-disconnect cleanup cost, so a large one-off tick in `packet_flood` is not mistaken for packet-inspection overhead. |
| `handshake_flood` | 2000 raw TCP connections from unique loopback sources `127.30.x.y`, concurrency 200, 150 ms grace, sockets held 1000 ms. | Application-layer admission: how many connections are closed before the grace point and the tick/CPU cost of the storm. |

The server is never exposed beyond `127.0.0.1`; all clients are synthetic
`minecraft-protocol` offline clients. The load generator and server share one
host, so their CPU and loopback work compete; treat absolute numbers as
host-specific and compare medians within one report.

### Reading the tables

- Cells are **median [min–max]** across fresh-server runs. Failed runs are
  excluded from medians and counted in `results.json`/the report.
- `tick_avg_ms`, `tick_p95_ms`, `tick_p99_ms`, `tick_max_ms` are per-tick server
  work measured by the probe. `Ticks over 50 ms` counts ticks that miss a 20 TPS
  budget. CPU is server-process CPU time relative to one core (can exceed 100%).
- A guard can disconnects clients during `packet_flood`; the resulting
  mass-disconnect cleanup can produce one large tick in Paper. The
  `mass_disconnect` control measures the same effect without violations. Compare
  p50/p95, CPU, connection outcomes and this control alongside the single max.
- `handshake_flood` counts a connection as still open only if it survives the
  grace period; `early_closed` therefore indicates application-level rejection.
  Vanilla has no admission guard and will normally keep all accepted sockets open.
- GC pause max and a long tick are not the same thing; both are captured so GC
  pauses can be ruled in or out. On a fresh JVM, class loading/JIT and Paper's
  first-use paths also add noise.

## Reproducing and comparing

1. Use the same Paper jar (SHA-256 is recorded in the report).
2. Use the exact Aegis jar whose SHA-256 is recorded; `run.ps1` defaults to the
   newest `dist` jar, so pass `-AegisJar` when comparing a specific build.
3. Run at least 3 rounds. The harness starts a new server for every
   label/scenario/round combination and cleans its run directory first.
4. Record the whole `results/<name>/` directory: `report.md`, `results.json`,
   environment metadata, raw per-run values and failure information.
5. For LPX, supply a licensed jar and record its SHA-256; do not publish the jar.
   Results are only comparable when both plugins use documented, comparable
   configs and the same server/proxy topology.

The committed baseline is in
[`results/2026-12-28-paper-1.21.11/report.md`](results/2026-12-28-paper-1.21.11/report.md)
with raw runs in `results/2026-12-28-paper-1.21.11/results.json`.

## Committed baseline identity

- Clean worktree at commit `96b4d70a239da6c14a007da42c197dafcdd621dc` when the
  benchmark metadata was captured (`gitDirty: false`).
- Paper 1.21.11 build 133 jar SHA-256:
  `2b1e11c038d4ea44d7932c3bbd00c41b120f7e5b7824dd008fdc4dd18e5e8db1`.
- AegisPacketShield 2.7.0 jar SHA-256:
  `0fa5f6ddc2be1e82eede1df86c807f1016bff23588d8939cdd784f34c4c0bb9a`.
- BenchmarkProbe 1.0.0 jar SHA-256:
  `567a78870a07859e002b94f744b40e4d86de110067b48aed50210b5083d2f96d`.
- `minecraft-protocol` 1.68.0; 3 rounds × 2 labels × 4 scenarios = **24/24**
  runs completed, 0 failed.
- LPX AntiPacketExploit: **not run** in the committed baseline (no licensed jar
  was available). See the comparator-status section of the generated report.

## Rebuilding the probe

The probe is compiled with JDK 21 against Paper API 1.21.1 plus its transitive
classpath. From the repository root, for example:

```powershell
mvn -q dependency:build-classpath "-Dmdep.outputFile=$env:TEMP\aps-bench-cp.txt"
$cp = Get-Content "$env:TEMP\aps-bench-cp.txt" -Raw
javac -encoding UTF-8 -proc:none -cp $cp -d "$env:TEMP\aps-bench-probe-classes" `
  benchmarks\probe\src\benchmark\BenchmarkProbe.java
Copy-Item benchmarks\probe\plugin.yml "$env:TEMP\aps-bench-probe-classes\plugin.yml"
jar cf benchmarks\probe\BenchmarkProbe.jar -C "$env:TEMP\aps-bench-probe-classes" .
```

The benchmark itself is Paper-only because the probe uses Paper's tick event and
`getAverageTickTime()`; functional validation for Folia/Spigot and proxy setups
lives in the main README.
