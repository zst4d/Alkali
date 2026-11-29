# Benchmark report

**No in-game tick-time, TPS or frame-time numbers are claimed.** This document
contains (1) the synthetic measurements that were actually run and are reproducible
from this repository, and (2) the in-game methodology that is specified but has not
been executed yet, with the reason.

---

## 1. Synthetic microbenchmarks (executed)

### Purpose

Each shipped patch removes a specific piece of work from a hot path. The synthetic
harness reproduces the *exact code shape* of that work - the same arithmetic, the
same object sizes, the same escape behaviour - so the effect of a patch can be
demonstrated and re-checked without a Minecraft installation. It does **not** claim
to measure a Minecraft server tick.

### Environment

| Item | Value |
|---|---|
| Date | 2026-11-29 |
| JVM | Temurin OpenJDK 1.8.0_514 (64-bit Server VM) |
| CPU / RAM | 2 vCPU, 4 GiB container, no swap |
| OS | Linux x86_64 (Ubuntu 24.04 container image) |
| Harness | `src/benchmark/java/.../AllocationBenchmark.java` |
| Runner | `./gradlew benchmark`, `./gradlew benchmarkNoEA` |

### Method

* 300,000 warm-up iterations, then 2,000,000 measured iterations per case
  (250,000 for the entity-sweep case, which operates on 1,024 elements per op).
* Wall time from `System.nanoTime()`; allocation from
  `com.sun.management.ThreadMXBean#getThreadAllocatedBytes` for the measuring thread.
* A `volatile` sink consumes the result of every iteration so nothing is dead-code
  eliminated.
* The collision case models ten block candidates per operation with three
  overlapping the entity box - a deliberately *generous* overlap ratio. Real
  collision queries contain mostly non-intersecting blocks, so the vanilla cost
  per candidate is dominated by the discarded allocation.
* `benchmarkNoEA` repeats the run with `-XX:-DoEscapeAnalysis` so that short-lived
  allocations that HotSpot can otherwise prove dead become visible and countable.

### Results

Default run (`./gradlew benchmark`):

| Case | Vanilla | Alkali | Change |
|---|---|---|---|
| Collision candidate (per candidate) | 23.5 ns, 64 B | 6.9 ns, 19.2 B | -70 % time, -70 % allocation |
| Collision candidates (per 1,000) | 23.5 us, 64,000 B | 6.9 us, 19,200 B | -70 % time, -70 % allocation |
| Empty potion-effect tick | 5 ns, 0 B measured | 4 ns, 0 B measured | allocation hidden by escape analysis |
| Empty-tick entity sweep (1,024 loaded, 0 unloaded) | 992 ns | 5 ns | -99 % time |

Run with escape analysis disabled (`./gradlew benchmarkNoEA`):

| Case | Vanilla | Alkali | Change |
|---|---|---|---|
| Collision candidate (per candidate) | 27.9 ns, 64 B | 6.7 ns, 19.2 B | -76 % time, -70 % allocation |  |
| Empty potion-effect tick | 10 ns, 40 B | 4 ns, 0 B | -60 % time, allocation removed |  |
| Empty-tick entity sweep (1,024 loaded, 0 unloaded) | 1,001 ns | 5 ns | -99 % time |  |

The 40 B/potion-tick figure is the `HashMap` key-set iterator that vanilla creates
and discards on every living-entity tick.

### How to read these numbers

They are **per isolated operation**, not per tick. A server tick contains very many
collision candidates and many entity ticks, so the absolute per-tick saving depends
entirely on the world. As an order-of-magnitude illustration only (not a measurement):
a mob-heavy world with, say, 400 living entities and a few hundred collision
candidates per entity tick would avoid roughly 0.4-1 MB/s of garbage and a few
hundred microseconds per second of CPU from these three patches. Actual tick time
must be measured in-game.

### Reproducing

```bash
./gradlew benchmark        # default JVM settings
./gradlew benchmarkNoEA    # -XX:-DoEscapeAnalysis, exposes short-lived allocations
```

Numbers vary with CPU, JVM build and background load. Compare ratios, not absolute
nanoseconds, across machines.

---

## 2. In-game benchmark procedure (specified, **not executed**)

Not executed because the environment this release was built in has no display, no
GPU, no client and no automated world harness: a 2 vCPU headless container. No
in-game number in this repository was produced by guesswork - there are none.

### Metrics

| Metric | How |
|---|---|
| Average / median / p95 / p99 / max tick time | Record per-tick duration with a Forge tick event timer; classify logged values while the scenario runs |
| TPS | `/forge tps` (Forge TimeTracker) sampled every 15 s |
| Per-entity-type CPU | `-Dforge.server.timings=true`, then `/forge tps` detail (World Tick Times / entity update times) |
| Allocation rate and GC | `-Xloggc:gc.log -XX:+PrintGCDetails -XX:+PrintGCDateStamps`; compare allocation total and GC pause totals |
| Profiler attribution | `/debug start`, run scenario 60 s, `/debug stop`, compare `debug/*.txt` sections (`tick`, `entities`, `regular`, `blockEntities`, `mobSpawner`) |
| Frame time (client scenarios) | `-Dforge...` none; use F3 graph only as a secondary signal, never primary |

Tick values are only comparable if the server is *not* CPU-saturated by chunk
generation, so each scenario is run after a 120 s warm-up on a pre-generated world.

### Scenarios (each 5 minutes, after warm-up)

| Scenario | Setup |
|---|---|
| Idle world | one player at spawn, no machines, no mobs, `doMobSpawning=false` |
| Entity-heavy | 500 passive mobs in a 40x40 pen, spawner disabled |
| Mob AI stress | 200 hostile mobs with active AI (villages, pathing), night time |
| Chunk loading / exploration | spectator flying a fixed 2,000-block route at constant speed |
| Block update stress | redstone clock banks (e.g. 50 independent 1-tick clocks) |
| Tile-entity heavy | 2,000 chests/furnaces ticking in a 64x64 area |
| Client (integrated server) | same entity-heavy world in singleplayer with F3 graph + JFR sampling of the client thread |

### Run matrix

For each scenario: **baseline** (mod absent) vs **all patches on** vs the three
patches individually (`collisionBoxAllocation=false`, `potionEffectIteration=false`,
`entityListCleanup=false`). Each configuration is run three times and the median run
is reported; the world seed, `server.properties`, Java flags and world save are
identical between runs and the world is restored from a snapshot before each run.

### Reporting

The report must include: Minecraft and Forge version, JVM version and flags, CPU,
RAM, OS, world seed and size, entity counts, the exact configuration, the raw
per-tick distribution (count, mean, median, p95, p99, max), TPS, allocation rate and
GC totals, and the profiler sections that changed. Percentages are only reported
relative to the same scenario's baseline, never against FPS.

When this is run, the results replace section 2 of this file. Until then, the only
verified performance evidence for Alkali is the synthetic section above.
