# Plan: async terrain generation, chunk status, delayed decoration

Generate terrain off the main thread, then decorate it under a per-frame budget instead of inline when a
chunk enters the cache.

**Status:** terrain generates on workers (steps 1, 2 and 6 are done). Left: steps 3 to 5 and the list below.

## Next, in this order

1. In-game check under JFR (recipe below): a new Vanilla map looks like b1.7.3; AC Island and Infinite are
   unchanged; the bedrock toggle works; springs and lakes still flow; "Generating level" is faster.
   Floating sand and gravel over caves is expected. If `addToTickNextTick` no longer shows up, decide
   whether to keep the mixing hash in
   [MixinTickNextTickData](../../src/main/java/dev/adventurecraft/awakening/mixin/world/MixinTickNextTickData.java).
2. Tick sets: maybe per-region array-based sets, not linked ones. Count the set sizes first (HUD line, ~3
   lines): no ticks are scheduled during decoration, so they may be small.
   - `scripts/TickHashCheck.java`, synthetic: the new hash gives 92.9 vs 598 ns/entry at 4M (HashSet
     add+remove), the same at ≤100k. Not measured in game since decoration stopped scheduling ticks.
   - With the new hash, `HashSet` beats `ObjectOpenHashSet` at ≥100k (load 0.5 nearly closes it).
     `LongOpenHashSet` of packed keys wins at 1k–10k (11.6 vs 16.1, 17.3 vs 19.6 ns) and loses at ≥1M
     (guess: fastutil shrinks on remove; pre-size to check).
   - The bench favours `HashSet` (adds and removes in one order) and spreads positions uniformly.
   - Per-region only pays if the time-ordered `TreeSet` moves per region too.
3. The `LevelData` copy constructor inject in
   [MixinWorldProperties](../../src/main/java/dev/adventurecraft/awakening/mixin/world/MixinWorldProperties.java)
   copies only `brightness`; every other AC field resets. Vanilla `toggleDimension` uses it both ways, so a
   nether round trip would save defaults to level.dat. First check whether AC maps can reach the nether.
4. Plan step 3 below.
5. Plan step 4 below. `postProcess` was 45.9% of main-thread samples (OreFeature 40%) in the measurement
   below. A later flight had `OreFeature.place` at 27%, accepted for now.

Later: drop `--checkChunkThreads` from the default `runClient` args in `build.gradle` (`checkMainThread`
showed 3.4% self).

## Chunk status

```
QUEUED → LOADING (disk I/O) ─┬─ found ───────────────→ READY
                             └─ missing → GENERATING ─→ READY       (off the main thread)
READY → IN_CACHE (lightLava, load(), deferred light)                (main thread, putChunk)
IN_CACHE → DECORATED (terrainPopulated)                             (main thread, budgeted)
DECORATED + the -x, -z, -x-z neighbours DECORATED → FINAL           (world gen is done with it)
```

Statuses up to READY live on the ticket; later ones on the chunk. Decorating chunk (x, z) writes into
x..x+1 × z..z+1, and is the only stage that crosses chunk borders. `isDoneDecorating` in
[MixinChunkCache](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunkCache.java)
already computes FINAL.

## Steps

1. **Keep terrain generation away from the level.** Done: `skipLightGapBeforeLoad` in
   [MixinChunk](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunk.java),
   `checkMainThread` in MixinChunkCache. New chunks are lit once decorated
   ([lighting plans](../lighting/README.md)).
2. **Async source on.** Done: `MixinChunkCache.init`. Pool the per-chunk source clones per thread only if
   JFR shows their noise buffers.
3. **Status on tickets, and taking finished ones without blocking** (~60 lines).
   - Add the status, `isReady()` and `tryGet()` to
     [ChunkTicket](../../src/main/java/dev/adventurecraft/awakening/world/level/chunk/ChunkTicket.java).
   - Each frame, within a time budget and nearest first, move READY tickets into the cache through the same
     code as `putChunk`, so `getChunk` rarely blocks.
4. **Delayed decoration** (~80 lines).
   - `putChunk` queues the 4 candidates (a `LongSet` of chunk keys) instead of calling `postProcess`. It
     ends with `finishChunksAround`, which relies on decoration having just run.
   - A per-frame step decorates queued chunks, nearest first, within a time budget. It skips unloaded or
     populated chunks, and waits for the +x, +z and +xz neighbours to be in the cache.
   - A feature that reaches an unloaded chunk still loads it synchronously. That chunk's candidates are
     queued, so recursion stops after one level.
   - Callers that need decorated terrain get a synchronous drain: spawn search (`level.isFindingSpawn`),
     `ac$requestChunks(..., wait = true)`, possibly saving. Audit all `getChunk` callers during startup.
5. **Mesh only FINAL terrain** (~50 lines). `selectChunksToRebuild` in
   [MixinWorldEventRenderer](../../src/main/java/dev/adventurecraft/awakening/mixin/client/render/MixinWorldEventRenderer.java)
   leaves a section pending until its chunk is FINAL, so it isn't meshed again when trees appear.
   Later neighbour changes already dirty it through `tileChanged`.
6. **Nearest-first tickets, bounded, cancelled outside the radius.** Done: `updateDirtyChunks` and
   `sweepFarChunks`. Discarding a ticket doesn't stop work already submitted.

## Decisions

- No ticks are scheduled during decoration, as in modern world generation; nothing relies on it.
- `instaTick` runs liquid ticks only, so springs still flow: fire next to a lava spring recursed until the
  stack overflowed. See `ac$addToTickNextTick` in
  [MixinWorld](../../src/main/java/dev/adventurecraft/awakening/mixin/world/MixinWorld.java).

## Risks

- **Thread safety of the cloned generator:** checked by reading code and bytecode (2026-12-26), no stress
  test. Each chunk gets its own clone (random, buffers, caves, biome source), and the noise objects the
  clones share aren't written after construction. One race is left: a trigger that swaps the biome map
  rewrites it while workers read it, so at worst one chunk mixes both maps. Leave it: chunks from before and after a
  swap don't match at their borders anyway.
- **Decoration order** already depends on how the player moves. RNG is seeded per chunk, but overlapping
  features (trees across borders) can differ from vanilla's order.
- **Startup and spawn:** anything expecting decorated terrain from `getChunk` needs step 4's drain.
- **Saving undecorated chunks** stores `terrainPopulated = false`. Vanilla decorates those on a later load;
  test it.

## Open questions

- Decoration and ticket budgets: fixed milliseconds per frame (say 2 ms), or from frame time?
- Run the per-frame steps from the render frame (`updateDirtyChunks`) or the level tick (20 TPS)?
- Should meshing wait for FINAL (step 5), or mesh early and accept trees popping in?

## Other open items

- The `getTopSolidBlock` overwrite in MixinWorld skips solid blocks from y=127 first (guess: for roofed
  maps).
- [MixinDimension](../../src/main/java/dev/adventurecraft/awakening/mixin/dimension/MixinDimension.java)
  casts `createRandomLevelSource`'s return value safely only because the HEAD inject cancels first.
- The saved `useImages` in level.dat is dead state.
- AC Infinite without bedrock can open caves into the void.

## Measuring

- Record: `./gradlew runClient -PrunJvmArgs="-XX:+DebugNonSafepoints
  -XX:StartFlightRecording=filename=<dir>/x-%p.jfr,settings=profile,dumponexit=true,jdk.ExecutionSample#period=1ms"`,
  summarize with `java scripts/JfrProfile.java <jfr> main [focus method]`.
- After each step, fly over new terrain, compare the main thread's share of `RandomLevelSource.getChunk`
  and `postProcess`, and check the log for the thread check.
- A separate worktree needs its `run/` set up: Loom could not download assets into a new `run/resources`.
- 2026-12-16, 241 s, 1 ms sampling, render distance 124: terrain generation moved to `World-Gen-Worker`
  (10,958 samples vs 93,615 main).

## Chunk-aligned stripes are not an async bug

Odd shores and sand/dirt stripes (AC Infinite, seed 2, near x=3087, z=19837) didn't line up with chunk
borders, while a race would show whole wrong 16×16 chunks. All chunks within 12 were
populated too. Likely causes: a flat coast, and vanilla
`ImprovedNoise.add`, whose 3D path caches gradients per y cell while the sand noise puts world z on that
axis (`buildAcSurfaces` makes the same call).

Not proven. A direct test: a command that generates nearby chunks on the main thread and several times on
the workers, then compares raw blocks (~60 lines).
