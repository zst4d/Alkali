# Alkali

A small, behaviour-preserving performance mod for **Minecraft 1.12.2 (Forge)**.

Alkali removes work that 1.12.2 performs and then throws away: redundant list
sweeps, collision boxes that are allocated and discarded, and iterator garbage in
entity ticking. Every patch is isolated in its own Mixin, has its own
configuration switch, and is designed to be *numerically identical* to the vanilla
code path it replaces.

It is not a renderer replacement, not a gameplay overhaul, and not a modpack.

**Status: 0.1.0 testing build.** Read [Known limitations](#known-limitations)
before putting it on a production server.

---

## Supported environment

| Component | Version |
|---|---|
| Minecraft | 1.12.2 |
| Forge | **1.12.2 build 2460 or newer** (declared as `required-after:forge@[14.23.0.2460,)`; smoke-tested on 14.23.0.2486, 14.23.5.2847 and 14.23.5.2860; compile target 14.23.5.2847) |
| Java | 8 |
| Mappings | MCP `stable_39` |
| Build system | ForgeGradle 2.3 + Gradle 4.10.3 |
| Transformations | Mixin 0.7.11 (bundled inside the JAR) |

14.23.5.2847 is only the *compile* target: Forge stopped publishing `userdev`
artifacts after it, so ForgeGradle 2.3 cannot build against 2851+. Because `@Mod`
declares `dependencies = "required-after:forge@[14.23.0.2460,)"` and nothing in the mod
uses a newer Forge API, one JAR covers every 1.12.2 build from 2460 onward, including
the 2851+ builds that only exist as runtime jars - 14.23.5.2860 was launched
successfully ([docs/TESTING.md](docs/TESTING.md#5-newest-tested-build-142352860)).
Forge never published a 1.12.2 build 2460 itself (that number is 1.12.1 only), so the
floor was smoke-tested on the oldest published 1.12.2 build, 14.23.0.2486 - see
[docs/TESTING.md](docs/TESTING.md#4-old-forge-build-142302486).

## Installation

1. Install Forge for Minecraft 1.12.2.
2. Drop `alkali-0.1.0.jar` into `mods/`.

The same JAR works on:

* a client-only installation,
* a dedicated server-only installation,
* singleplayer (integrated server),
* mixed installations where only one side has the mod.

Alkali sends no packets, registers no commands, adds no blocks or items and
declares `acceptableRemoteVersions = "*"`, so the two sides never need to match.
All three optimisations are shared-side code that runs identically on the physical
client and the dedicated server.

## Configuration

`config/alkali.cfg` is generated on first launch. One category per subsystem, one
boolean per patch, all defaulting to `true`:

```ini
blocks {
    B:collisionBoxAllocation=true
}
entities {
    B:potionEffectIteration=true
}
world {
    B:entityListCleanup=true
}
```

Every option is read at the point of use, so changing it (file + reload, or the
Forge config GUI) applies without restarting. A missing or unreadable file falls
back to the defaults. Start-up logs one line per patch so you can see what is
active:

```
[alkali]: Optimisations enabled: 3/3
[alkali]:   [on] world.entityListCleanup
[alkali]:   [on] blocks.collisionBoxAllocation
[alkali]:   [on] entities.potionEffectIteration
```

## Optimisations

| # | Option | Vanilla path | What Alkali changes |
|---|---|---|---|
| 1 | `blocks.collisionBoxAllocation` | `Block.addCollisionBoxToList(BlockPos, AxisAlignedBB, List, AxisAlignedBB)` | Vanilla allocates `blockBox.offset(pos)` for **every** solid block in an expanded collision query, then throws it away when it does not intersect. Alkali evaluates the same comparison arithmetically and skips the method only for those allocate-and-discard candidates; a candidate that does intersect runs through the original body untouched. |
| 2 | `entities.potionEffectIteration` | `EntityLivingBase.updatePotionEffects()` | Vanilla allocates a `HashMap` key-set iterator on every tick of every living entity, including the many mobs that have no potion effects at all. Alkali uses the shared empty iterator when the map is empty. |
| 3 | `world.entityListCleanup` | `World.updateEntities()` | Vanilla calls `loadedEntityList.removeAll(unloadedEntityList)` every tick. `ArrayList.removeAll` walks and rewrites the whole backing array even when the unload list is empty; the return value is discarded. Alkali skips the call when there is nothing to remove. |

Why these are behaviour-preserving is argued patch by patch in
[docs/RESEARCH.md](docs/RESEARCH.md#behaviour-preservation-arguments).

Deliberately **not** included (each rejected for a concrete reason) and what was
measured instead are documented in the same file, along with the research notes on
mob spawning, chunk entity lists, AI task iteration, pathfinding and lighting.

## Compatibility

* No access transformers, no public API changes, no whole-class replacements.
* Each patch targets one method with `@Redirect`/`@Inject`; `require = 0` means a
  missing or renamed target disables that patch instead of crashing the game.
  Run with `-Dmixin.debug.verbose=true` to see which injections applied.
* Mixin 0.7.11 is bundled, so no other mod is required.
* Mods that replace the same vanilla methods may conflict; see
  [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md).

## Building

Requires **JDK 8** (ForgeGradle 2.3 does not run on newer Java) and network access
to the Forge and Maven Central repositories on the first build.

```bash
./gradlew build           # tests + reobfuscated mod JAR in build/libs
./gradlew setupDecompWorkspace   # MCP-named sources (for IDE use / reading vanilla)
./gradlew test            # differential unit tests
./gradlew benchmark       # synthetic microbenchmarks (not an in-game benchmark)
```

The wrapper pins Gradle 4.10.3. `build` also runs `verifyReobfJar`, which fails the
build if the produced JAR still carries MCP member names (the plain and the
reobfuscated jar share a file name in `build/libs`, and shipping the former makes the
mixins throw `NoSuchFieldError` on a production server). `build` produces
`alkali-0.1.0.jar` with:

* `FMLCorePlugin` + `FMLCorePluginContainsFMLMod` (Forge coremod bootstrap),
* `TweakClass: org.spongepowered.asm.launch.MixinTweaker` (Mixin launch hook),
* `MixinConfigs` + the generated `mixins.alkali.refmap.json` (SRG/notch name
  remapping), and
* the reobfuscated `com.imtasell.alkali` classes.

### Development workspace

`./gradlew runClient` and `./gradlew runServer` run Alkali as a real mod with Mixin
**active** and a real mod container, so the patches, `run/config/alkali.cfg` and the
toggle summary can all be exercised without building a JAR. Two things are set up for
that:

* The generated `GradleStart` launcher hardcodes Forge's tweak class but forwards
  unknown arguments to LaunchWrapper, so `build.gradle` passes `--tweakClass
  org.spongepowered.asm.launch.MixinTweaker --mixin mixins.alkali.json` and
  `-Dmixin.debug.verbose=true`.
* FML only discovers mods from its game classpath and from JARs in `run/mods`; the
  project's classes are on the launcher classpath instead. The run tasks therefore
  copy a plain dev JAR (`alkali-dev.jar`, MCP names, no coremod manifests) into
  `run/mods`, which is what creates the mod container.

`run/logs/latest.log` then shows:

```
[GradleStart]: Extra: [--tweakClass, org.spongepowered.asm.launch.MixinTweaker, --mixin, mixins.alkali.json]
[mixin]: Selecting config mixins.alkali.json
[mixin]: Preparing mixins.alkali.json (3)
[mixin]: Mixing MixinWorld from mixins.alkali.json into net.minecraft.world.World
[mixin]: Mixing MixinEntityLivingBase from mixins.alkali.json into net.minecraft.entity.EntityLivingBase
[mixin]: Mixing MixinBlock from mixins.alkali.json into net.minecraft.block.Block
[FML]: Forge Mod Loader has identified 5 mods to load
[alkali]: Configuration loaded from .../run/config/alkali.cfg
[alkali]: Optimisations enabled: 3/3
```

Dev classes carry MCP names, so the mixins resolve targets by name; the refmap is
only used in the obfuscated environment. The dev JAR is generated by the
`devModJar` task and removed with `run/`.

## Benchmarks

Only synthetic microbenchmarks of the exact code shapes have been measured so far:

| Case | Vanilla | Alkali |
|---|---|---|
| Collision candidate (per candidate) | 23.5 ns, 64 B | 6.9 ns, 19.2 B |
| Empty potion-effect tick | 10 ns, 40 B | 4 ns, 0 B |
| Empty-tick entity sweep (1024 entities) | 992 ns | 5 ns |

Measured on JDK 8u514, 2 vCPU container; reproducible with `./gradlew benchmark`
and `./gradlew benchmarkNoEA`.

**No in-game tick-time improvement is claimed yet.** FPS and TPS numbers require a
real world and a real client; the methodology to collect them, the exact scenarios
and the metrics are specified in [docs/BENCHMARKS.md](docs/BENCHMARKS.md), which
explains what was and was not run.

## Known limitations

* No client-side rendering patch ships yet - the client renderer could not be
  verified in the environment this build was produced in, and shipping an
  unverified render patch was judged worse than shipping nothing.
* No in-game tick-time, TPS or frame-time benchmarks have been run yet (see above).
* Not tested against modpacks or with other performance mods installed.
* Mixin patch targets are pinned to 1.12.2 method signatures; a mod that replaces
  the same methods can prevent a patch from applying (it never corrupts the class).

## Documentation

| File | Contents |
|---|---|
| [docs/RESEARCH.md](docs/RESEARCH.md) | Vanilla code analysis, per-patch correctness argument, rejected candidates |
| [docs/BENCHMARKS.md](docs/BENCHMARKS.md) | Benchmark methodology, measured results, in-game procedure |
| [docs/TESTING.md](docs/TESTING.md) | What was verified, how, and with what output |
| [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) | Compatibility policy, risks, diagnostics |

## License

See [LICENSE](LICENSE). Design inspiration: [Lithium](https://github.com/CaffeineMC/lithium)
for modern Minecraft. Alkali is an independent 1.12.2 implementation; no Lithium
code is used or backported.
