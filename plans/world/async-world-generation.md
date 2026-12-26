# Plan: async terrain generation, chunk status, delayed decoration

Generate terrain off the main thread, then decorate it under a per-frame budget instead of inline
when a chunk enters the cache.

**Status:** terrain generates on workers (steps 1 and 2) and step 6 is done. Left: ticket status
(step 3), delayed decoration (step 4), meshing only final terrain (step 5) and the "Next" list.

## Next, in this order

1. In-game check under JFR (recipe below): a new Vanilla map looks like b1.7.3; AC Island and
   Infinite are unchanged; the bedrock toggle works; springs and lakes still flow; "Generating
   level" is faster. Floating sand and gravel over caves is expected. Does `addToTickNextTick`
   still show up? If not, decide whether to keep the mixing hash in
   [MixinTickNextTickData](../../src/main/java/dev/adventurecraft/awakening/mixin/world/MixinTickNextTickData.java).
2. Tick sets. Linked sets are not wanted; the idea is per-region array-based sets. Count the set
   sizes first (HUD line, ~3 lines): no ticks are scheduled during decoration, so they may be small.
   - `scripts/TickHashCheck.java`, synthetic: the new hash gives 92.9 vs 598 ns/entry at 4M
     (HashSet add+remove), the same at ≤100k. Not measured in game since ticks stopped being
     scheduled during decoration.
   - With the new hash, `HashSet` beats `ObjectOpenHashSet` at ≥100k (load 0.5 nearly closes it).
     `LongOpenHashSet` of packed keys wins at 1k–10k (11.6 vs 16.1, 17.3 vs 19.6 ns) and loses at
     ≥1M (guess: fastutil shrinks on remove; pre-size to check).
   - The bench adds then removes in one order (favours `HashSet` node locality) and uses uniform
     positions (no chunk clustering).
   - Per-region only pays if the time-ordered `TreeSet` moves per region too.
3. Spawn search fix (~25 lines): a new world's spawn is found with the default AC Island generator.
   Pass Create a Map's `WorldGenProperties` through `getWorld` → `ExWorld.createWorld` →
   `initWorld` and copy them before `createLevelSource` when the world is new. Then drop the field
   copying in [GuiCreateNewMap](../../src/main/java/dev/adventurecraft/awakening/common/GuiCreateNewMap.java)
   and `updateChunkProvider` (only caller). The Vanilla-defaults `if` there moves with it.
4. The `LevelData` copy constructor inject in
   [MixinWorldProperties](../../src/main/java/dev/adventurecraft/awakening/mixin/world/MixinWorldProperties.java)
   copies only `brightness`; every other AC field resets. Vanilla `toggleDimension` uses it both
   ways, so a nether round trip would save defaults to level.dat. First check whether AC maps can
   reach the nether.
5. Plan step 3 below.
6. Plan step 4 below. `postProcess` was 45.9% of main-thread samples (OreFeature 40%) in the
   measurement below. A later flight had `OreFeature.place` at 27% of main, which was accepted for
   now.

Later: drop `--checkChunkThreads` from the default `runClient` args in `build.gradle`
(`checkMainThread` showed 3.4% self).

## Chunk status

```
QUEUED → LOADING (disk I/O) ─┬─ found ───────────────→ READY
                             └─ missing → GENERATING ─→ READY       (off the main thread)
READY → IN_CACHE (lightLava, load(), deferred light)                (main thread, putChunk)
IN_CACHE → DECORATED (terrainPopulated)                             (main thread, budgeted)
DECORATED + the -x, -z, -x-z neighbours DECORATED → FINAL           (world gen is done with it)
```

Statuses up to READY live on the ticket; later ones on the chunk. Decorating chunk (x, z) writes
into x..x+1 × z..z+1, and is the only stage that crosses chunk borders.
`isDoneDecorating` in
[MixinChunkCache](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunkCache.java)
already computes FINAL.

## Steps

1. **Keep terrain generation away from the level.** Done: `skipLightGapBeforeLoad` in
   [MixinChunk](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunk.java),
   `checkMainThread` in MixinChunkCache. New chunks are lit once decoration is done
   ([lighting plans](../lighting/README.md)).
2. **Async source on.** Done: `MixinChunkCache.init`. Cloning the source per chunk allocates noise
   buffers lazily; a per-thread pool of clones only if JFR shows it.
3. **Status on tickets, and taking finished ones without blocking** (~60 lines).
   [ChunkTicket](../../src/main/java/dev/adventurecraft/awakening/world/level/chunk/ChunkTicket.java)
   exists, but has no status.
   - Add the status and `isReady()` / `tryGet()`.
   - Add a main-thread step each frame (time-budgeted, nearest first) that moves READY tickets into
     the cache through the same code as `putChunk`, so `getChunk` rarely blocks.
4. **Delayed decoration** (~80 lines).
   - `putChunk` no longer calls `postProcess`; it adds the 4 candidates to a decoration queue (a
     `LongSet` of chunk keys).
   - A per-frame step decorates queued chunks, nearest first, within a time budget. It skips
     unloaded or already populated chunks, and leaves a chunk queued until its +x, +z and +xz
     neighbours are in the cache.
   - A feature that reaches an unloaded chunk still loads it synchronously. That chunk's candidates
     are queued, not decorated inline, so recursion stops after one level.
   - Callers that need decorated terrain get a synchronous drain for the chunks they ask about:
     spawn search (`level.isFindingSpawn`), `ac$requestChunks(..., wait = true)`, possibly saving.
     Audit all `getChunk` callers during startup.
   - `putChunk` ends with `finishChunksAround`, which relies on decoration having just run.
5. **Mesh only FINAL terrain** (~50 lines). `selectChunksToRebuild` in
   [MixinWorldEventRenderer](../../src/main/java/dev/adventurecraft/awakening/mixin/client/render/MixinWorldEventRenderer.java)
   leaves a section pending until its chunk is FINAL, so it isn't meshed again when trees appear.
   Later neighbour changes already dirty it through `tileChanged`.
6. **Nearest-first tickets, bounded, cancelled outside the radius.** Done: `updateDirtyChunks`
   requests per section, `sweepFarChunks` in MixinChunkCache discards far tickets. Discarding does
   not stop work already submitted.

## Decisions

- No ticks are scheduled during decoration, as in modern world generation; nothing relies on it.
- `instaTick` runs liquid ticks only, so springs still flow: fire next to a lava spring recursed
  until the stack overflowed. See `ac$addToTickNextTick` in
  [MixinWorld](../../src/main/java/dev/adventurecraft/awakening/mixin/world/MixinWorld.java).

## Risks

- **Thread safety of the cloned generator.** The noise classes look unchanged after construction,
  but not every mixin on them, nor on `Biome`/`BiomeSource`, has been checked. The
  `level.random.nextInt()` in `LevelChunk.<init>` is harmless apart from being nondeterministic.
- **Decoration order** changes with the player's path. RNG is seeded per chunk, but overlapping
  features (trees across borders) can come out differently than in vanilla's order. That already
  depends on how the player moves.
- **Startup and spawn:** anything expecting decorated terrain from `getChunk` needs step 4's drain.
- **Saving undecorated chunks** stores `terrainPopulated = false`. Vanilla decorates those on a
  later load; test it.

## Open questions

- Decoration and ticket budgets: fixed milliseconds per frame (say 2 ms), or from frame time?
- Run the per-frame steps from the render frame (`updateDirtyChunks`) or the level tick (20 TPS)?
- Should meshing wait for FINAL (step 5), or mesh early and accept trees popping in?

## Other open items

- The `getTopSolidBlock` overwrite in MixinWorld skips solid blocks from y=127 first (guess: for
  roofed maps).
- [MixinDimension](../../src/main/java/dev/adventurecraft/awakening/mixin/dimension/MixinDimension.java)
  casts `createRandomLevelSource`'s return value safely only because the HEAD inject cancels first.
- The saved `useImages` in level.dat is dead state.
- AC Infinite without bedrock can open caves into the void.

## Measuring

- Record: `./gradlew runClient -PrunJvmArgs="-XX:+DebugNonSafepoints
  -XX:StartFlightRecording=filename=<dir>/x-%p.jfr,settings=profile,dumponexit=true,jdk.ExecutionSample#period=1ms"`,
  summarize with `java scripts/JfrProfile.java <jfr> main [focus method]`.
- After each step, fly over new terrain, compare the main thread's share of
  `RandomLevelSource.getChunk` and `postProcess`, and check the log for the thread check.
- Launching from a separate worktree needs its `run/` set up: Loom could not download assets into a
  new `run/resources`.
- 2026-12-16, 241 s, 1 ms sampling, render distance 124: terrain generation moved to
  `World-Gen-Worker` (10,958 samples vs 93,615 main).

## Chunk-aligned stripes are not an async bug

A 2026-12-18 report (AC Infinite, seed 2, near x=3087, z=19837) of odd shores and sand/dirt stripes:
nothing lined up with chunk borders and all chunks within 12 were populated, while a race would show
whole wrong 16×16 chunks. The causes that fit are a flat coast (straight one-block shorelines) and
vanilla `ImprovedNoise.add`, whose 3D path caches gradients per y cell while the sand noise puts
world z on that axis (`buildAcSurfaces` makes the same call).

Not proven. A direct test: a command that generates nearby chunks on the main thread and several
times on the workers, then compares raw blocks (~60 lines).
