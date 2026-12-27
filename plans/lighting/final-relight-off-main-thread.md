# Final chunk relight: cheaper, then off the main thread

Part A makes `ac$finishLight` cheaper where it runs now, with the same output. Part B moves what is left to
a worker thread, if a profile still says it's worth it.

**Status:** part A's code (steps 1–4) is done. Next is step 5, one JFR flight. Part B is not started.

## Code

- [MixinChunkCache](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunkCache.java)
  `finishChunksAround`: calls `ac$finishLight` on the main thread once decoration is done.
- [MixinChunk](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunk.java)
  `ac$finishLight`, `ac$relight`, `updateLightAcrossBorder`.
- [ChunkLight](../../src/main/java/dev/adventurecraft/awakening/world/level/chunk/ChunkLight.java): the
  light computation, from a chunk's own arrays.

## Part A: cheaper, on the main thread

Steps 1–4 are done, each bit-identical to the old code: `ChunkLight.finish`, `sky` (column light in a byte
scratch), `seedSky` (seeds only where light can move) and `block` (seeded from emitters). The bench that
checks this (`/lightbench`, `scripts/lightbench.sh`) is only on `local/benches`, and goes away once step 5
is measured.

5. **Measure, then decide on part B.** Record a JFR flight like the baseline below and write
   `ac$finishLight`'s share of main here. If it is under about 3%, stop and ask whether part B is worth its
   ~170 lines; otherwise go on.

Also done: generation uses `ChunkLight.sky` (`spreadSkyLightBeforeLoad` in MixinChunk) and skips vanilla's
column walk; a block at y 127 now counts in the heightmap, so `ac$finishLight` no longer recalculates it;
`recalcHeightOnly` no longer keeps `minHeight`, which nothing reads.

Possible follow-ups, only if a profile still shows them: pack only the columns the block spread touched (a
256-bit mask); pack the sky only between the lowest and highest y touched per column.

### Measurements

- **Baseline for step 5:** JFR 2026-12-19 (184 s, new world, render distance 64, flying, 1 ms sampling,
  `DebugNonSafepoints`): `ac$finishLight` was 9.4% of main-thread samples, steady at 9–13% per 20 s.
- **Bench, 2026-12-20:** `ChunkLight.finish` went from 68.7 to 37.5 µs per chunk (−45%). It leaves out
  `updateLightHash`, `setTilesDirty`, the border updates and the then `recalcHeightmapOnly`, and counts
  positional light as 0. From that, `ac$finishLight` drops to about 5.6% of main (a guess).
- **Another setup, not step 5's flight** (2026-12-20: copy of a saved new world, 2 min along +x, main
  samples from 20 to 120 s): 1.2–1.4% of main.

## Part B: off the main thread

6. **Split into snapshot, compute and apply, still synchronous (~80 lines).** New class
   `world/level/chunk/FinalLight`:
   - `static Snapshot take(LevelChunk chunk)`, main thread: copies `blocks` (32 KiB) and the heightmap,
     builds the emission table and an opacity table (256 bytes, `min(Tile.lightBlock[id], 15)`), and records
     `sky = !hasCeiling`.
   - `static Result compute(Snapshot s)`, any thread: `ChunkLight.sky` and `ChunkLight.block` into new
     arrays. The first positional id sets `needsLevel` and stops.
   - `ExChunk.ac$applyLight(Result r)`, main thread: put both light arrays into the chunk's layers with
     `ac$setFlat`, `markUnsaved()`, clear `lightPending`, then `updateLightHash`, `setTilesDirty` and the
     border updates as today.
   - `ChunkLight` reads opacity from the passed table instead of `Tile.lightBlock`, because the clear-water
     option changes water's opacity on the main thread
     ([MixinGameOptions](../../src/main/java/dev/adventurecraft/awakening/mixin/client/options/MixinGameOptions.java)
     `updateWaterOpacity`) and a worker would mix both values. Output is unchanged.
   - `ac$finishLight` becomes `take`, `compute`, then `apply`, or today's path when `needsLevel`. Check with
     the scenes below that nothing changed.
7. **Compute on a worker; apply once per frame (~90 lines).**
   - Executor: `ACMod.CHUNK_LIGHT_EXECUTOR`, a single platform thread `Chunk-Light-Worker` at
     `ACMainThread.WORKER_PRIORITY`. In `WORLD_GEN_EXECUTOR` light would wait behind the generation backlog.
     One thread is plenty at a few hundred chunks per second and about 100 µs each (guess, from the bench),
     and keeps the `ChunkLight` scratch at one per thread.
   - `MixinChunk` gets `@Unique boolean lightInFlight` (not saved). `lightPending` stays true until apply, so
     the border rule, the heightmap-only branch in `setTileAndData` and the saved `AcLightPending` keep
     working. `finishChunksAround` submits only chunks that are pending, not in flight and done decorating.
   - `MixinChunkCache` keeps an `ArrayDeque<CompletableFuture<FinalLight.Result>>` on the main thread.
     Submit with `CompletableFuture.supplyAsync(() -> FinalLight.compute(s), executor)`.
   - New `ExChunkCache.ac$applyFinishedLight()`, called first in `MixinWorld.updateLights` (when
     `chunkSource instanceof ExChunkCache`), so the border updates it queues run in the same call. While the
     head future `isDone()`, `join()` it (a failure is thrown on the main thread, not swallowed) and apply
     it if
     - the chunk is still the one in its cache slot and `loaded` (else drop it: it was unloaded and is saved
       as pending);
     - `Arrays.equals(snapshot.blocks, chunk.blocks)` (else clear `lightInFlight` and submit again; count
       these);
     - the snapshot's opacity table still equals the current one (else submit again, as above):
       `updateWaterOpacity` relights only chunks that aren't light-pending, so it skips one in flight, which
       would keep light for the old setting (read from the code; not tested);
     - not `needsLevel` (else run the synchronous path).
   - `prepareLevel`
     ([MixinMinecraft](../../src/main/java/dev/adventurecraft/awakening/mixin/client/MixinMinecraft.java),
     the `ac$requestChunks` loop): add `ExChunkCache.ac$awaitFinishedLight()`, which joins and applies
     everything in flight, before `while (this.level.updateLights())`, so the first frame has finished light.
   - Show in-flight and resubmitted counts on the `W:` line while testing; drop them after.
   - Measure as in step 5: `ac$finishLight`'s share should become the apply cost (copies, borders, dirty
     marking). Check from `Chunk-Light-Worker`'s samples that it keeps up.

## Open points

- **Stale check:** there is no modification counter. Comparing the snapshot with the live `blocks` (guess:
  about a microsecond) needs no hooks and ignores set-and-restore writes such as `setBlockIDWithMetadataTemp`.
  Metadata only matters to positional light, which runs on the main thread. With palette sections, pick a
  counter bumped in `ac$setTileAndData` instead.
- **How often a result is stale:** unknown (candidates: liquid flow and player edits at the generation
  edge); the resubmit count answers it. If a chunk keeps changing, finish it synchronously after 3 tries (recommended;
  add only if the count shows it).
- **Rendering before apply:** meshes built in between use the temporary light and are rebuilt after apply;
  compare the mesh build count if flights look busier. Step 5 of
  [async world generation](../world/async-world-generation.md) would hide it.
- **Memory:** about 64 KiB per chunk in flight; a handful expected (guess). No bound unless the `W:` line
  shows a backlog.

## Things to keep working

- AC blocks with positional light. `ExBlock.neighborLit` and the player torch are render-time only.
- Dimensions with `hasCeiling`: no sky layer.
- Saves: same format and `AcLightPending` flag. A chunk saved while in flight is saved as pending and
  finished again after loading.
- Nothing reads half-applied light: chunk saves, mesh building (`LevelRegion.read`) and apply all run on the
  main thread.

## Other plans

- [Palette-compressed chunks](../world/palette-compressed-chunks.md), step 5, gives `ChunkLight`
  section-aware entry points. Step 6's snapshot takes `blocks` through `ac$copyBlocks` once that exists, or
  copies sections once storage has switched. The sky above the
  heightmap is already one fill per column, so per-section skipping mostly saves the emission pass (6.6% of
  `ac$finishLight` before part A) and the walk through translucent blocks.
- [Breadth-first light engine](breadth-first-light-engine.md) step 2 replaces the border updates'
  `LightUpdate` boxes. Neither plan needs the other.

## Check

- Bench (part A): `/lightbench` reports 0 mismatching chunks.
- Scenes, new world with Vanilla terrain and with AC Infinite: overhangs and tree shadows after fast flights;
  caves open to the sky; lava lakes and underground lava; oceans and lakes (also with clear water on); leaf
  canopies; a Nether visit.
- Part B also: place and break blocks in chunks just generated at the edge (stale results); save and quit
  during a fast flight, reload, and look at the chunks that were in flight.
- JFR: record as in [async world generation](../world/async-world-generation.md) and summarize with
  `java scripts/JfrProfile.java --buckets=20 <jfr> main 'ac$finishLight'`. Sample counts are not milliseconds, so compare shares of main between
  flights of the same length over new terrain.
