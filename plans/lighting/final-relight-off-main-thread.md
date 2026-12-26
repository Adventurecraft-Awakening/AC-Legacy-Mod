# Final chunk relight: cheaper, then off the main thread

Part A makes `ac$finishLight` cheaper where it runs now, with the same output. Part B moves what is
left to a worker thread, if a profile after part A still says it's worth it.

**Status:** part A's code (steps 1–4) is done. Next is step 5, one JFR flight. Part B (steps 6 and
7) is not started.

## Code

- [MixinChunkCache](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunkCache.java)
  `finishChunksAround`: calls `ac$finishLight` on the main thread once decoration is done.
- [MixinChunk](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunk.java)
  `ac$finishLight`, `ac$relight`, `updateLightAcrossBorder`.
- [ChunkLight](../../src/main/java/dev/adventurecraft/awakening/world/level/chunk/ChunkLight.java):
  the light computation, from a chunk's own arrays.

## Part A: cheaper, on the main thread

Each step's output had to be bit-identical to the old code's. The bench that checks this
(`/lightbench`, `scripts/lightbench.sh`) is temporary and only on `local/benches`. It goes away
once step 5 is measured.

1. Done: `ChunkLight.finish`, and the bench.
2. Done: `ChunkLight.sky` (column light in a byte scratch).
3. Done: `ChunkLight.seedSky` (sky seeds only where light can move).
4. Done: `ChunkLight.block` (block light seeded from emitters).
5. **Measure, then decide on part B.** Record a JFR flight like the baseline below and write
   `ac$finishLight`'s share of main here. If it is under about 3% of main, stop and ask whether
   part B is worth its ~170 lines; otherwise go on.

Also done with part A: generation uses `ChunkLight.sky` (`spreadSkyLightBeforeLoad` in MixinChunk)
and skips vanilla's column walk; a block at y 127 now counts in the heightmap, so `ac$finishLight`
no longer recalculates it; `recalcHeightOnly` no longer keeps `minHeight` (nothing reads it).

Possible follow-ups, only if a profile still shows them: pack only the columns the block spread
touched (a 256-bit mask); pack the sky only between the lowest and highest y the spread touched per
column and `Arrays.fill` the rest.

### Measurements

- **Baseline for step 5:** JFR 2026-12-19 (184 s, new world, render distance 64, flying, 1 ms
  sampling, `DebugNonSafepoints`): `ac$finishLight` was 9.4% of main-thread samples, steady at
  9–13% per 20 s.
- **Bench, 2026-12-20:** all of part A took `ChunkLight.finish` from 68.7 to 37.5 µs per chunk
  (−45%). It leaves out `updateLightHash`, `setTilesDirty`, the border updates and the then
  `recalcHeightmapOnly`, and counts positional light as 0. Estimate from that: `ac$finishLight`
  drops to about 5.6% of main (a guess; step 5 measures it).
- **Another setup, not step 5's flight:** in the flights that measured light stored per section
  (2026-12-20: copy of a saved new world, 2 min along +x, main samples from 20 to 120 s),
  `ac$finishLight` was 1.2 → 1.4% of main (before → after that change).

## Part B: off the main thread

6. **Split into snapshot, compute and apply, still synchronous (~80 lines).** New class
   `world/level/chunk/FinalLight`:
   - `static Snapshot take(LevelChunk chunk)`, main thread: copies `blocks` (32 KiB) and the
     heightmap (already up to date), builds the emission table and an opacity table (256 bytes,
     `min(Tile.lightBlock[id], 15)`), and records `sky = !hasCeiling`.
   - `static Result compute(Snapshot s)`, any thread: `ChunkLight.sky` and `ChunkLight.block` into
     new arrays. Positional ids are not asked; their first occurrence sets `needsLevel` and stops.
   - `ExChunk.ac$applyLight(Result r)`, main thread: put both light arrays into the chunk's layers
     with `ac$setFlat`, `markUnsaved()`, clear `lightPending`, then `updateLightHash`,
     `setTilesDirty` and the border updates as today.
   - `ChunkLight` reads opacity from the passed table instead of `Tile.lightBlock`; output is
     unchanged (light never exceeds 15). Reason: the clear-water option changes water's
     `lightBlock` on the main thread
     ([MixinGameOptions](../../src/main/java/dev/adventurecraft/awakening/mixin/client/options/MixinGameOptions.java)
     `updateWaterOpacity`), and a worker reading it meanwhile would mix both values.
   - `ac$finishLight` becomes `take`, `compute`, then `apply`, or today's path when `needsLevel`.
     Check with the scenes below that nothing changed.
7. **Compute on a worker; apply once per frame (~90 lines).**
   - Executor: `ACMod.CHUNK_LIGHT_EXECUTOR`, a single platform thread `Chunk-Light-Worker` at
     `ACMainThread.WORKER_PRIORITY`. Not `WORLD_GEN_EXECUTOR`: its queue holds the generation
     backlog while flying, and light would wait behind it. One thread is plenty at a few hundred
     chunks per second and about 100 µs each (guess, from the bench), and the `ChunkLight` scratch
     stays one per thread.
   - `MixinChunk` gets `@Unique boolean lightInFlight` (not saved). `lightPending` stays true until
     apply, so the border rule (a pending neighbour does both sides later), the heightmap-only
     branch in `setTileAndData` and the saved `AcLightPending` keep working. `finishChunksAround`
     submits only chunks that are pending, not in flight and done decorating.
   - `MixinChunkCache` keeps an `ArrayDeque<CompletableFuture<FinalLight.Result>>` on the main
     thread. Submit with `CompletableFuture.supplyAsync(() -> FinalLight.compute(s), executor)`.
   - New `ExChunkCache.ac$applyFinishedLight()`, called first in `MixinWorld.updateLights` (when
     `chunkSource instanceof ExChunkCache`): while the head future `isDone()`, `join()` it (a
     failure is thrown on the main thread, not swallowed) and apply it if
     - the chunk is still the one in its cache slot and `loaded` (else drop it: it was unloaded
       and is saved as pending);
     - `Arrays.equals(snapshot.blocks, chunk.blocks)` (else clear `lightInFlight` and submit
       again; count these);
     - the snapshot's opacity table still equals the current one (else submit again, as above).
       Toggling clear water changes water's opacity but no blocks, and `updateWaterOpacity` relights
       only chunks that aren't light-pending, so it skips a chunk in flight. Without this check that
       chunk would keep light for the old setting (from reading the code; not tested);
     - not `needsLevel` (else run the synchronous path).
     The border updates it queues then run in the same `updateLights` call.
   - `prepareLevel`
     ([MixinMinecraft](../../src/main/java/dev/adventurecraft/awakening/mixin/client/MixinMinecraft.java),
     the `ac$requestChunks` loop): add `ExChunkCache.ac$awaitFinishedLight()`, which joins and
     applies everything in flight, before `while (this.level.updateLights())`, so the first frame
     has finished light.
   - Show in-flight and resubmitted counts on the `W:` line while testing; drop them after.
   - Measure: JFR flight as in step 5; `ac$finishLight`'s share should become the apply cost
     (copies, borders, dirty marking). Check `Chunk-Light-Worker`'s samples to see it keeps up.

## Open points

- **Stale check:** there is no modification counter. Comparing the snapshot with the live `blocks`
  (guess: about a microsecond) needs no hooks and ignores set-and-restore writes such as
  `setBlockIDWithMetadataTemp`. Metadata only matters to positional light, which runs on the main
  thread. With palette sections a counter bumped in `ac$setTileAndData` is simpler; pick that then.
- **How often a result is stale:** unknown (candidates: liquid flow and player edits at the
  generation edge). The resubmit count answers it. If a chunk keeps changing, finish it
  synchronously after 3 tries (recommended; add only if the count shows it).
- **Rendering before apply:** meshes built in between use the temporary light and apply marks them
  dirty, which may add mesh rebuilds; compare the mesh build count if flights look busier. Step 5
  of [async world generation](../world/async-world-generation.md) (mesh only FINAL terrain) would
  hide it.
- **Memory:** about 64 KiB per chunk in flight; a handful expected in flight (guess). No bound
  unless the `W:` line shows a backlog.

## Things to keep working

- AC blocks with positional light. `ExBlock.neighborLit` and the player torch are render-time only
  and don't touch stored light.
- Dimensions with `hasCeiling`: no sky layer.
- Saves: same format and `AcLightPending` flag. A chunk saved while in flight is saved as pending
  and finished again after loading.
- Chunk saves and mesh building (`LevelRegion.read`) copy the light on the main thread, and apply
  runs there, so nothing reads half-applied light.

## Depends on, conflicts with

- [Palette-compressed chunks](../world/palette-compressed-chunks.md), step 5,
  gives `ChunkLight` section-aware entry points. Step 6's snapshot takes `blocks` through
  `ac$copyBlocks` once that plan's accessors exist, or copies sections once storage has switched. Since step 2 the sky
  above the heightmap is one fill per column, so per-section skipping mostly saves the emission
  pass (6.6% of `ac$finishLight` before part A) and the walk through translucent blocks.
- [Breadth-first light engine](breadth-first-light-engine.md) step 2 replaces the border updates'
  `LightUpdate` boxes. Neither plan needs the other, and this one doesn't need its step 5.

## Check

- Bench (part A): `/lightbench` reports 0 mismatching chunks.
- Scenes, new world with Vanilla terrain and with AC Infinite: overhangs and tree shadows after
  fast flights; caves open to the sky; lava lakes and underground lava; oceans and lakes (also
  with clear water on); leaf canopies; a Nether visit.
- Part B also: place and break blocks in chunks just generated at the edge (stale results); save
  and quit during a fast flight, reload, and look at the chunks that were in flight.
- JFR: record with `./gradlew runClient --offline -PrunJvmArgs="-XX:+DebugNonSafepoints
  -XX:StartFlightRecording=filename=<dir>/x-%p.jfr,settings=profile,dumponexit=true,jdk.ExecutionSample#period=1ms"`
  and summarize with `java scripts/JfrProfile.java --buckets=20 <jfr> main 'ac$finishLight'`.
  Sample counts are not milliseconds, so compare shares of main between flights of the same length
  over new terrain.
