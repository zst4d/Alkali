# Research notes

All line numbers refer to the MCP `stable_39` sources of Minecraft 1.12.2 with
Forge 14.23.5.2847, as produced by `./gradlew setupDecompWorkspace`
(`build/tmp/recompileMc/sources`).

Vanilla code paths were read before anything was changed. This file records what
was inspected, what was kept, and what was rejected and why - the rejected list
matters as much as the shipped one, because a rejected patch is a compatibility
risk that was not taken.

---

## Shipped patches

### 1. Collision box allocation - `blocks.collisionBoxAllocation`

**Vanilla path.** `World.getCollisionBoxes(Entity, AABB)` (`World.java:1504`) walks
an expanded block volume (one block of padding on every axis) and calls
`IBlockState.addCollisionBoxToList(...)` for every position. The default
implementation (`Block.java:616`) delegates to the static helper
`Block.addCollisionBoxToList(BlockPos, AxisAlignedBB, List, AxisAlignedBB)`
(`Block.java:625`):

```java
protected static void addCollisionBoxToList(BlockPos pos, AxisAlignedBB entityBox,
                                            List<AxisAlignedBB> collidingBoxes,
                                            @Nullable AxisAlignedBB blockBox) {
    if (blockBox != NULL_AABB) {
        AxisAlignedBB axisalignedbb = blockBox.offset(pos);   // allocation
        if (entityBox.intersects(axisalignedbb)) {
            collidingBoxes.add(axisalignedbb);
        }
    }
}
```

**Unnecessary work.** `AxisAlignedBB.offset(BlockPos)` (`AxisAlignedBB.java:337`)
allocates a 64-byte object. The overwhelming majority of solid blocks inside the
padded volume do not intersect the entity, so the object is allocated, tested once
and discarded. This helper is called several times per entity per tick (`Entity.move`,
`Entity.doBlockCollisions`, AI, rails, pistons) and many more times per tick on a
busy server.

**Change.** Evaluate `entityBox.intersects(blockBox.offset(pos))` without building
the box (`CollisionMath.intersects`, injected at the head of the static helper) and
cancel the method only when that test fails. Candidates that do intersect are left
to the untouched vanilla body, which allocates and adds exactly one box as before.
The patch therefore only removes the allocate-and-discard case; it never reimplements
the part of the body that has an observable effect, and it keeps other mixins'
injections into the helper alive for every box that is actually added.

**Why it is identical.** `offset(BlockPos)` computes
`minX + (double) pos.getX()` etc. and `AxisAlignedBB.intersects(AxisAlignedBB)`
(`AxisAlignedBB.java:458`) compares

```java
this.minX < other.maxX && this.maxX > other.minX &&
this.minY < other.maxY && this.maxY > other.minY &&
this.minZ < other.maxZ && this.maxZ > other.minZ
```

Folding `pos` into the right-hand side performs exactly the same additions and the
same strict comparisons; there is no reassociation, no reordering and no rounding
difference. `CollisionMathTest` verifies this against the real
`AxisAlignedBB.intersects` for 200,000 random box pairs plus NaN and infinite
coordinates. `NULL_AABB` is `null` in 1.12.2 (`Block.java:64`), and the guard is
reproduced exactly.

**Compatibility risk.** Low. The touched method is a `protected static` helper;
blocks that override the instance method `addCollisionBoxToList` still get their own
logic, because that override point is untouched. A mod that replaces the static
helper body, or injects into it, keeps its logic for every candidate that collides
(the patch only short-circuits candidates that produce no box at all). A mod that
adds collision boxes for non-colliding candidates would be skipped - that is
documented in `docs/COMPATIBILITY.md` together with the option to turn the patch off.
The injector declares `require = 0`, so if the helper is removed or its descriptor
changes, Mixin logs a warning and the patch is skipped rather than failing the
class.

### 2. Potion effect iteration - `entities.potionEffectIteration`

**Vanilla path.** `EntityLivingBase.updatePotionEffects()` (`EntityLivingBase.java:676`),
called once per tick from `EntityLivingBase.onUpdate()`:

```java
Iterator<Potion> iterator = this.activePotionsMap.keySet().iterator();
```

**Unnecessary work.** `HashMap#keySet()` returns a cached view, but `iterator()`
allocates a `KeyIterator` every time. For mobs without potion effects - the normal
case - the loop body never runs; the iterator is pure garbage. On a server with a
few hundred mobs this is a steady stream of short-lived objects.

**Change.** Return `Collections.emptySet()` from the redirected `keySet()` call when
the map is empty, so the loop's `iterator()` comes from the shared (allocation-free)
`Collections.EmptyIterator`.

**Why it is identical.** The loop condition is `hasNext()`, which is `false` for an
empty iterator, so no body statement runs; no `ConcurrentModificationException` can
be thrown either. Everything after the loop is untouched.

**Compatibility risk.** Low. Only the `keySet()` call inside `updatePotionEffects`
is redirected; other mods' potion logic (`onUpdate`, `PotionExpiryEvent`) is
unchanged.

### 3. Entity list cleanup - `world.entityListCleanup`

**Vanilla path.** `World.updateEntities()` (`World.java:1856`), first thing after the
weather-effect loop (`World.java:1901`):

```java
this.profiler.endStartSection("remove");
this.loadedEntityList.removeAll(this.unloadedEntityList);
```

**Unnecessary work.** `ArrayList#removeAll` in Java 8 implements `batchRemove`,
which scans the receiver's backing array and rewrites it element by element. It
does that even when the argument collection is empty, which is the case on almost
every tick. With 1,024 loaded entities this measured ~1 µs per tick of pure waste on
the test machine (see `docs/BENCHMARKS.md`).

**Change.** Skip the call when `unloadedEntityList` is empty.

**Why it is identical.** `removeAll` on an empty collection returns `false` and
leaves the list untouched; the return value is not used by the caller.

**Compatibility risk.** Very low. The list object, its contents and the order of
the surrounding operations are untouched; the guard is only taken when the argument
list is empty.

---

## Rejected candidates

These were investigated and deliberately not shipped. Each would have needed either
a behavioural trade-off or a fragile transformation.

### Mob spawner chunk allocation (`WorldEntitySpawner.findChunksForSpawning`)

`WorldEntitySpawner.java:35` allocates 289 `ChunkPos` objects per player per tick to
test membership in `eligibleChunksForSpawning`, and `getRandomChunkPosition`
(`:193`) allocates a `BlockPos` per eligible chunk per creature type.

A shadow `long` keyed set can skip the `ChunkPos` allocation for chunks already in
the set with identical semantics, but it only helps when player spawn areas overlap:
with a single player every position is new and the set adds a hash probe for nothing.
Replacing the `Set<ChunkPos>` itself with a primitive set would change `HashSet`
iteration order, which feeds `Collections.shuffle` and therefore changes *where mobs
spawn* - a gameplay change, not an optimisation. Rejected as a behaviour risk with a
workload-dependent (and sometimes negative) benefit.

### Chunk entity list iteration (`Chunk.getEntitiesWithinAABBForEntity`)

`Chunk.java:956` iterates `ClassInheritanceMultiMap` instances. Each `iterator()`
allocates the iterator plus an `Iterators.unmodifiableIterator` wrapper, and the
backing store is an identity `HashSet` whose iteration order is observable (it
determines the order entities are pushed and collided with). Avoiding the wrappers
requires bypassing the public iteration order. Rejected: the only allocation-free
version changes entity processing order.

### AI task iteration (`EntityAITasks.onUpdateTasks`)

`EntityAITasks.java:64` iterates `taskEntries` and `executingTaskEntries` (both
`LinkedHashSet`s) two to four times per entity tick, allocating iterators. An
`ArrayList` mirror maintains the same insertion order and removes the allocations,
but it costs four redirects plus a rebuild path in the `iterator.remove()` branch and
is sensitive to injection ordinals. Benefit is on the order of a couple of small
objects per mob per tick; the complexity was not judged worth it before in-game
measurement exists. Candidate for a follow-up release.

### Entity update order / reverse iteration (`World.updateEntities`)

Iterating `loadedEntityList` backwards would turn O(n) removals into O(1), but it
changes the order in which entities tick, which is observable (entity pushing,
collision resolution between mobs). Rejected.

### Pathfinding (`PathNavigate.getPathToPos`, `PathFinder`)

The per-request `ChunkCache` and node allocations are a real cost, but reuse changes
path results in edge cases and interacts badly with modded path navigators. Not
attempted.

### Lighting and chunk section shortcuts

`Chunk.getLightSubtracted`/`getLightFor` (`Chunk.java:502`) already mask coordinates
and bail out on `NULL_BLOCK_STORAGE`, and `World.getLight` (`World.java:742`) only
allocates above y=256. Nothing worth changing.

### Client rendering

`RenderChunk`, `BlockModelRenderer` and the chunk upload path are the largest
client-side costs, but none of it could be verified in this environment (headless,
no GPU, no client). Shipping an unverified renderer patch would violate the
correctness-first rule, so 0.1.0 has no client-only patch. The shared patches still
run inside the client's integrated server and client world tick.

---

## Behaviour-preservation checklist

For each shipped patch:

* **Entity AI decisions** - unchanged: no AI code is touched.
* **Mob spawning** - unchanged: the spawner is not patched (see rejected list).
* **Redstone / block update order** - unchanged: no block update path is touched.
* **Collision results** - identical predicate, differential-tested
  (`CollisionMathTest`, 200,000 random cases).
* **Physics** - unchanged: `Entity.move` and motion code untouched.
* **World generation** - unchanged: no generator code touched.
* **Rendering appearance** - unchanged: no renderer code touched.
* **Sound** - unchanged.
* **Modded blocks/entities** - `require = 0` on every injector; vanilla override
  points (`addCollisionBoxToList` instance method, potion events, entity list) are
  preserved.
* **Chunk load/unload, entity add/remove, dimension changes** - the entity list
  guard only fires when the unload list is empty, i.e. when vanilla would have done
  nothing.
* **Client/server sync** - no packets, no field writes, no tick skipping.
