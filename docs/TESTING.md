# Testing and verification

Everything below was executed in the environment described, using the artefacts in
this repository. Anything not executed is listed explicitly in
[Not verified](#not-verified).

## Environment

| Item | Value |
|---|---|
| Minecraft | 1.12.2 |
| Forge | 14.23.5.2847 (dev target and server under test) |
| Java | Temurin 1.8.0_514 |
| Gradle | 4.10.3 (wrapper) |
| Mappings | MCP `stable_39` |
| Server test | 1.12.2 Forge installer, `--installServer`, flat world, 85 s uptime |
| Old-build server test | 1.12.2 Forge **14.23.0.2486** (oldest 1.12.2 build on Forge's Maven), same JAR and world |
| Newest-build server test | 1.12.2 Forge **14.23.5.2860** (runtime-only build, no `userdev`), same JAR and world |
| Dev launcher | `./gradlew runServer` (ForgeGradle 2.3 launcher, flat world) |

## 1. Build

```
./gradlew build
> Task :test PASSED
> Task :reobfJar
> Task :build
BUILD SUCCESSFUL
```

`build/libs/alkali-0.1.0.jar` (981 KB) was inspected:

* `META-INF/MANIFEST.MF` contains `FMLCorePlugin`, `FMLCorePluginContainsFMLMod`,
  `ForceLoadAsMod`, `TweakClass: org.spongepowered.asm.launch.MixinTweaker` and
  `MixinConfigs: mixins.alkali.json`.
* `mixins.alkali.json` and `mixins.alkali.refmap.json` are present.
* The refmap contains searge and notch entries for all three targets, e.g.
  `updateEntities -> Lnet/minecraft/world/World;func_72939_s()V`.
* References in the compiled mixins are reobfuscated: `Block.NULL_AABB` appears as
  `field_185506_k`, `AxisAlignedBB.offset(BlockPos)` as `func_186670_a`.
* The Mixin library (570 class entries) is bundled, so no other mod is required.
* `mcmod.info` is expanded with the correct version.

`build` also runs `verifyReobfJar`, which fails if the JAR still contains MCP member
names. It exists because an earlier build of this project left the plain (dev-named)
jar in `build/libs` - the classes loaded and all three mixins applied, but the
collision patch then threw `NoSuchFieldError: NULL_AABB` on the first entity tick
that actually collided, which the short smoke runs had not produced:

```
Caused by: java.lang.NoSuchFieldError: NULL_AABB
    at net.minecraft.block.Block.handler$alkali$skipDiscardedCollisionBox$zza000(Block.java:2750)
```

`./gradlew clean build` regenerates the correctly reobfuscated jar, and the check
turns that failure mode into a build failure. The production runs in sections 3 and 4
were repeated with a JAR that passes it.

## 2. Unit tests

```
./gradlew test
CollisionMathTest > matchesVanillaForRandomBoxes PASSED     (200,000 random pairs)
CollisionMathTest > touchingFacesDoNotIntersect PASSED
CollisionMathTest > overlappingBoxIntersects PASSED
CollisionMathTest > handlesNonFiniteCoordinatesLikeVanilla PASSED  (±0, NaN, ±Inf)
4 tests completed, 0 failed
```

These are differential tests: the fast predicate is compared with the actual vanilla
`AxisAlignedBB.intersects(blockBox.offset(pos))` expression on the real
`AxisAlignedBB` class.

## 3. Dedicated server, production (obfuscated) environment

A stock 1.12.2 Forge server was installed with the official installer, the built JAR
was placed in `mods/`, and the server ran for 85 seconds with a world loaded before
`stop`.

Observed in the log:

```
[FML]: Loading tweaker org.spongepowered.asm.launch.MixinTweaker from alkali-0.1.0.jar
[mixin]: SpongePowered MIXIN Subsystem Version=0.7.11 ... Env=SERVER
[mixin]: Mixing MixinWorld from mixins.alkali.json into net.minecraft.world.World
[mixin]: Mixing MixinEntityLivingBase from mixins.alkali.json into net.minecraft.entity.EntityLivingBase
[mixin]: Mixing MixinBlock from mixins.alkali.json into net.minecraft.block.Block
[FML]: Forge Mod Loader has identified 5 mods to load
[alkali]: Optimisations enabled: 3/3
[DedicatedServer]: Done (3.117s)! For help, type "help" or "?"
```

* All three transformations applied to the obfuscated classes (`Mixing ...` lines
  require `-Dmixin.debug.verbose=true`).
* No injection warnings or errors (with `-Dmixin.debug.verbose=true`, a failed
  injection would log `Injection warning`/`Critical injection failure`; none
  appeared).
* No exceptions during world generation, 45+ s of ticking with entities moving and
  colliding in a loaded world, or shutdown.
* `config/alkali.cfg` was generated with the three documented options.
* Dimension load/unload (-1, 0, 1) and world save completed normally.

The config file was then edited to `B:collisionBoxAllocation=false` and the server
restarted: the start-up summary reported `[off] blocks.collisionBoxAllocation`
alongside `Optimisations enabled: 2/3`, confirming that the option is read at start
up and drives the runtime toggle the patch checks. All three options were restored
to `true` afterwards.

## 4. Old Forge build (14.23.0.2486)

Forge 1.12.2 build 2460 is the declared support floor
(`required-after:forge@[14.23.0.2460,)` in `@Mod`), but Forge never published a 1.12.2
build 2460 - that build number exists for 1.12.1 only, and
`forge-1.12.2-14.23.0.2460-universal.jar` returns HTTP 404. The oldest 1.12.2 build on
`maven.minecraftforge.net` is **14.23.0.2486**, so that is what was used to check the
floor.

The same JAR was installed into a fresh `--installServer` of 14.23.0.2486 and run for
40 seconds on the same flat world:

```
[FML]: Forge Mod Loader version 14.23.0.2486 for Minecraft 1.12.2 loading
[FML]: Loading tweaker org.spongepowered.asm.launch.MixinTweaker from alkali-0.1.0.jar
[FML]: Forge Mod Loader has identified 6 mods to load
[alkali]: Optimisations enabled: 3/3
Done (4.094s)! For help, type "help" or "?"
Stopping server
```

The sixth mod is `mercurius_updater`, the updater that the 2486 installer adds to
`mods/` itself. Exit status 0, no `Injection warning`/`Critical injection failure`, no
exceptions while ticking, and the only `ERROR` line is FML's usual `FML appears to be
missing any signature data`. Section 3 was repeated with the same JAR on 14.23.5.2847
(exit 0, 3/3, `Done (3.117s)`), and the newest build is covered in section 5.

## 5. Newest tested build (14.23.5.2860)

Forge stopped publishing `userdev` artifacts for 1.12.2 after 14.23.5.2847, so 2851
and later - including **14.23.5.2860** - exist only as runtime jars and cannot be
compiled against with ForgeGradle 2.3. The `@Mod` dependency range
`required-after:forge@[14.23.0.2460,)` already admits them, so supporting them is a
matter of verification rather than code.

The official 14.23.5.2860 installer was run with `--installServer` in a fresh
directory, the same JAR was placed in `mods/`, and the same flat world ran for 45 s
before `stop`:

```
[FML]: Forge Mod Loader version 14.23.5.2860 for Minecraft 1.12.2 loading
[FML]: Loading tweaker org.spongepowered.asm.launch.MixinTweaker from alkali-0.1.0.jar
[FML]: Forge Mod Loader has identified 5 mods to load
[alkali]: Optimisations enabled: 3/3
Done (1.259s)! For help, type "help" or "?"
```

A second run with `-Dmixin.debug.verbose=true` confirmed that all three patches were
transformed into the obfuscated classes, with no injection warnings:

```
[mixin]: Mixing MixinWorld from mixins.alkali.json into net.minecraft.world.World
[mixin]: Mixing MixinEntityLivingBase from mixins.alkali.json into net.minecraft.entity.EntityLivingBase
[mixin]: Mixing MixinBlock from mixins.alkali.json into net.minecraft.block.Block
[alkali]: Optimisations enabled: 3/3
Done (1.201s)! For help, type "help" or "?"
```

Exit status 0 both times, no exception during 45 s of ticking with entities moving and
colliding, and a clean stop. Forge's promotions list 14.23.5.2864 as the latest 1.12.2
build; it belongs to the same generation as 2860 but was not tested here.

## 6. Development workspace (runServer)

The generated ForgeGradle launcher passes only Forge's tweak class, so `build.gradle`
adds `--tweakClass org.spongepowered.asm.launch.MixinTweaker --mixin
mixins.alkali.json` (GradleStart forwards unknown arguments to LaunchWrapper) and
`-Dmixin.debug.verbose=true`.

Mixin alone is not enough for the mod container: FML discovers mods from its game
classpath - Forge's own dependencies here - and from JARs in `run/mods`, while the
project's `build/classes` output sits on the launcher classpath. The run tasks
therefore copy a plain dev JAR (`alkali-dev.jar`: MCP-named classes and resources, no
`FMLCorePlugin`/`TweakClass` manifest entries, which would make FML treat it as a
tweaker-only jar) into `run/mods`. That JAR is discovered like a normal mod and
creates the container.

`./gradlew runServer` (70 s of ticking, then `stop`) logs:

```
[GradleStart]: Extra: [--tweakClass, org.spongepowered.asm.launch.MixinTweaker, --mixin, mixins.alkali.json]
[GradleStart]: Running with arguments: [--tweakClass, net.minecraftforge.fml.common.launcher.FMLServerTweaker, --tweakClass, org.spongepowered.asm.launch.MixinTweaker, --mixin, mixins.alkali.json, --tweakClass, net.minecraftforge.gradle.tweakers.CoremodTweaker]
[mixin]: Selecting config mixins.alkali.json
[mixin]: Remapping refMap mixins.alkali.refmap.json using .../mcp_stable/39/1.12.2/srgs/srg-mcp.srg
[mixin]: Preparing mixins.alkali.json (3)
[mixin]: Mixing MixinWorld from mixins.alkali.json into net.minecraft.world.World
[mixin]: Mixing MixinEntityLivingBase from mixins.alkali.json into net.minecraft.entity.EntityLivingBase
[mixin]: Mixing MixinBlock from mixins.alkali.json into net.minecraft.block.Block
[FML]: Forge Mod Loader has identified 5 mods to load
[alkali]: Configuration loaded from .../run/config/alkali.cfg
[alkali]: Optimisations enabled: 3/3
[alkali]:   [on] world.entityListCleanup
[alkali]:   [on] blocks.collisionBoxAllocation
[alkali]:   [on] entities.potionEffectIteration
[FML]: Forge Mod Loader has successfully loaded 5 mods
Done (1.380s)! For help, type "help" or "?"
```

All three patches are transformed into the dev classes (MCP names, refmap remapped
srg->mcp), the mod container is registered, `run/config/alkali.cfg` is generated with
the three options, and the toggle summary is printed. The same toggles drive the
patches in this run, because the mod container and the mixins resolve the same
`Toggles` class from the launcher classpath.

## 7. Client-only safety

Alkali contains no `@SideOnly(Side.CLIENT)` classes, no client-only imports, no
renderer hooks and no reference to `net.minecraft.client.*` or
`net.minecraftforge.fml.client.*` outside the `ConfigChangedEvent` located in
`net.minecraftforge.fml.client.event` (which is a plain FML event class shipped on
both sides). Nothing in the JAR can therefore load client classes on a dedicated
server; the server test above is the practical confirmation.

## Not verified

| Item | Reason |
|---|---|
| Client launch, rendering, frame time | No display or GPU in the build environment; the client cannot be launched headlessly |
| In-game tick time / TPS / GC impact | No automated world harness; methodology specified in `BENCHMARKS.md` |
| Modpack and multi-mod compatibility | Not tested against any modpack or other performance mod |
| Long-running stability (> minutes, many players) | Single 85 s smoke run with no players connected |
| `runClient` (client rendering/gameplay) | No display or GPU; only `runServer` could be executed in the workspace |

These are limitations of this build environment, not passes. Do not read absence of
a failure above as evidence of correctness in those areas.
