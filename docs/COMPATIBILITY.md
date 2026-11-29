# Compatibility notes

Alkali is a coremod. It does not add content, does not change public APIs and does
not replace classes - but it does transform three vanilla methods, so the
compatibility rules matter.

## Design rules

1. **One patch, one method.** No whole-class overwrites, no access transformers,
   no reflection into vanilla fields, no `@Overwrite`.
2. **Never break the game to gain a microsecond.** Every injector declares
   `require = 0` and the config `defaultRequire` is `0`. If another mod removes or
   renames a target, the affected patch is skipped instead of throwing during class
   loading.
3. **Preserve vanilla extension points.** Overridable instance methods, Forge events
   and public fields are untouched:
   * `Block#addCollisionBoxToList(IBlockState, World, BlockPos, AABB, List, Entity, boolean)`
     (the instance method blocks actually override) still runs for every modded block.
   * The shared static helper it usually calls,
     `Block#addCollisionBoxToList(BlockPos, AABB, List, AABB)`, still runs its body for
     every candidate that actually collides. Alkali only short-circuits the case where
     the body would allocate a box, fail the intersection test and discard it - see the
     table below.
   * `PotionExpiryEvent`, `PotionAddedEvent`, `onFinishedPotionEffect` etc. are not
     altered.
   * `World.loadedEntityList` / `unloadedEntityList` types, contents and ordering are
     not changed.
4. **Both sides safe.** No packets, no field writes that affect synchronisation, no
   tick skipping. `acceptableRemoteVersions = "*"`.

## Patch targets and conflict behaviour

| Patch | Transform | Target | If the target is changed by another mod |
|---|---|---|---|
| `blocks.collisionBoxAllocation` | `@Inject(HEAD, cancellable)`, cancels **only** when the candidate cannot collide | `Block.addCollisionBoxToList(BlockPos, AxisAlignedBB, List, AxisAlignedBB)` | The helper body is bypassed only for a candidate whose offset box cannot intersect the entity box - the case in which vanilla allocates a box, fails exactly that test and drops it. A mod that reimplements, overwrites or injects into the helper still executes its own code for every box that is actually added, so its results are unchanged. Not covered: a mod that adds or removes collision boxes for candidates that do **not** intersect, or that deletes the method (then Mixin logs a warning and the patch is skipped). Disable `blocks.collisionBoxAllocation` if you run such a mod. |
| `entities.potionEffectIteration` | `@Redirect` on `Map.keySet()` | `EntityLivingBase.updatePotionEffects` | Another mod that *also* redirects the same call site produces a Mixin "critical" error for that class. This is inherent to `@Redirect`; it is the only one of the three with this property. |
| `world.entityListCleanup` | `@Redirect` on `List.removeAll` | `World.updateEntities` | Same as above if another mod redirects the identical call. Injections (`@Inject`) by other mods in the same method are unaffected. |

If you see a Mixin conflict error naming `MixinWorld` or
`MixinEntityLivingBase`, disable the corresponding option in `config/alkali.cfg`
(keeping `Mixins` loaded but inactive) or remove the other mod, and report it.

## Bundled Mixin

Mixin `0.7.11-SNAPSHOT` is shaded into the JAR and started with
`TweakClass: org.spongepowered.asm.launch.MixinTweaker` from the mod JAR's manifest.
This means:

* No Mixin dependency, no MixinBooter, no Sponge is required.
* If several mods bundle *different* Mixin versions, the first loaded version wins
  the classes and the others are ignored; observable behaviour depends on load
  order. This is the normal situation for 1.12.2 Mixin mods but has **not** been
  tested with any specific combination here.
* MixinBooter / CleanMix / SpongeForge coexistence is **untested**. If you use
  MixinBooter you may prefer to disable Alkali's bundled copy by launching with
  `-Dmixin.env.disableRefMap=false` and letting MixinBooter register
  `mixins.alkali.json` (it reads the `MixinConfigs` manifest attribute), but treat
  that as unsupported until reported working.

## Diagnostics

| What | How |
|---|---|
| Which options are active | Start-up log: `[alkali]: Optimisations enabled: n/3` |
| Which mixins applied | `-Dmixin.debug.verbose=true` → `Mixing MixinX from mixins.alkali.json into ...` |
| Which injections failed | `-Dmixin.debug.verbose=true` → `Injection warning` / `Critical injection failure` |
| Where a class was modified | `-Dmixin.debug.export=true` writes transformed classes to `.mixin.out/` |
| Disable one patch | Set its option to `false`; the mixin stays applied but returns to the vanilla path immediately |

## What is explicitly not guaranteed

* Compatibility with every mod, modpack or performance-mod combination.
* Compatibility with mods that replace `World.updateEntities` or
  `EntityLivingBase.updatePotionEffects` wholesale (those two patches are `@Redirect`s
  and conflict with a redirect of the same call site).
* Full compatibility with a mod that replaces `Block.addCollisionBoxToList` and expects
  to run for candidates that collide with nothing; Alkali still short-circuits exactly
  those candidates (see the table above and disable the option if that applies).
* Any behaviour on Minecraft versions other than 1.12.2 or on non-Forge loaders.

Known incompatibilities reported by users should be added here with the mod name,
version and the exact log line.
