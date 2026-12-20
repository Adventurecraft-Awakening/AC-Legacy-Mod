# Final chunk relight: cheaper, then off the main thread

Part A makes `ac$finishLight` cheaper where it runs now, with the same output. Part B moves
what is left to a worker thread, if a profile after part A still says it's worth it.

## Today

- When world generation is done with a chunk (it and its -x, -z and -x-z neighbours are
  decorated), `MixinChunkCache.finishLightAround` calls `ExChunk.ac$finishLight` on the main
  thread. `putChunk` calls it for the 3×3 chunks around each chunk it loads, so chunks that were
  saved while light-pending (`AcLightPending`) are finished the same way.
- `ac$finishLight` (`MixinChunk`), in order:
  - `recalcHeightmapOnly()` (vanilla): heightmap and `minHeight`, and it sets `unsaved`, which is
    what gets the finished light saved and the pending flag cleared on disk.
  - Sky, unless `hasCeiling`: `ChunkLight.columnSky`, then `ChunkLight.spread` seeded from every
    block below the highest column (`maxHeight`) with light above 1.
  - Block light: zero the array, then one pass over the 32,768 blocks with the per-id emission
    table (`ac$emissionTable`); ids with positional light (`hasPositionalLight`: light bulbs,
    trigger and redstone-power blocks) ask `getBlockLightValue` at their position. Then
    `ChunkLight.spread` seeded from all blocks.
  - `updateLightHash`, `setTilesDirty` over the chunk plus one block around it, and
    `updateLightAcrossBorders` for the 4 neighbours: where a border block would rise, it queues
    `Level.updateLight` boxes, skipping neighbours that are unloaded or light-pending.
- `ChunkLight.spread` unpacks the nibbles into a byte per block (thread-local scratch), scans
  for seeds, runs a raise-only breadth-first fill (`IntFifoQueue` of `x << 11 | z << 7 | y`)
  and packs the bytes back into nibbles.
- `ChunkLight.columnSky` zeroes the array, then walks each column down from y 127, writing a
  nibble per block (read-modify-write of the shared byte) until the light runs out. Above the
  ground that is about 60 writes of 15 per column.

## Where the time goes

JFR 2026-12-19 (184 s, new world, render distance 64, 1 ms sampling, `DebugNonSafepoints`):
`ac$finishLight` is 9.4% of main-thread samples, steady at 9–13% per 20 s while flying. By
callee and line:

| Part | Share of `ac$finishLight` |
|---|---|
| `columnSky` | 48.1% (about 30% of it in `setNibble`) |
| `spread`, sky | 22.2% |
| `spread`, block light | 13.7% |
| self (emission pass) | 6.6% |
| `recalcHeightmapOnly` | 5.5% |
| `updateLightAcrossBorders`, `ac$emissionTable`, `setTilesDirty` | 3.7% |

Inside `spread`: unpack 18%, seed scan 23%, pack 18%, the fill itself about 40%.

In the same flight `Level.updateLights` → `LightUpdate.update` is another 6.5% of main
(6–9% per 20 s). `setTileAndData` there calls no light updates (pending chunks take the
heightmap-only branch), so that is most likely the border updates queued by this method and by
chunk loads. That part belongs to
[the breadth-first light engine](breadth-first-light-engine.md) step 2, not this plan.

Earlier: 220–240 µs per chunk on 2026-12-17 from a temporary timing line, before the emission
table (`90e2056c`).

## Plan A: cheaper, on the main thread

Each step's output must be bit-identical to today's: the bench in step 1 checks that. All
steps live in `ChunkLight` and `MixinChunk`; the generation-time `spreadSkyLightBeforeLoad`
keeps calling `spread` as it is.

1. **Move the computation into `ChunkLight`, and add a bench.** Two commits.
   - **1a (kept, ~40 lines moved):** add
     `ChunkLight.finish(byte[] blocks, byte[] heightMap, byte[] emission, PositionalLight positional, boolean sky, byte[] skyLight, byte[] blockLight)`
     with everything between `recalcHeightmapOnly()` and `updateLightHash()`, and a nested
     `@FunctionalInterface interface PositionalLight { int lightAt(int index); }` for emission
     entries of -1. `ac$finishLight` passes
     `i -> ((ExBlock) Tile.tiles[this.blocks[i] & 0xFF]).getBlockLightValue(this.level, bx + (i >> 11), i & 127, bz + ((i >> 7) & 15))`.
     No change in output.
   - **1b (temporary, ~70 lines plus a ~150-line copy):** copy today's `ChunkLight` to
     `ChunkLightReference` and add a `/lightbench [rounds]` command in `ServerCommands`. Over
     loaded chunks within the render distance that are not light-pending and not the empty
     chunk: copy `blocks` and `heightMap`, run both versions into fresh arrays (positional ids
     count as 0 in both), compare with `Arrays.equals`, and print chunks, mismatching chunks
     and µs per chunk for each (one warm-up round, then the best of `rounds`). It never writes
     into a chunk. Remove both with a revert at the end of plan A, or ask whether to keep them.
   - Measure: `/lightbench 5` in a new world at render distance 64 after flying a bit. This is
     the before number for every step below.
2. **Column sky straight into the scratch, from the heightmap (~35 lines).** Replace
   `columnSky` + the sky `spread` call with `ChunkLight.sky(blocks, heightMap, skyLight)`:
   - Zero the byte scratch. Per column with height `h` (`recalcHeightmapOnly` just ran, so blocks
     `h..126` all have `lightBlock` 0): if block 127 also has `lightBlock` 0, `Arrays.fill` the
     scratch with 15 from `max(h, 1)` to 127, then walk down from `h - 1` with light 15,
     subtracting `lightBlock`, while it stays above 0 and `y > 0`. Otherwise (a non-clear block
     at y 127, rare) walk the whole column as `columnSky` does now. y 0 is never written, as in
     vanilla `recalcHeightmap`.
   - Then seed, fill and pack as `spread` does, without the unpack.
   - Removes the per-block nibble writes and the sky unpack. Guess: `columnSky`'s 48% drops
     to a few percent; the bench says.
3. **Seed sky light only where it can move (~35 lines).** Today every block below the highest
   column with light above 1 is a seed, mostly open air surrounded by 15. Seed instead, per
   column, only:
   - `y` in `[max(h, 1), H)`, where `H` is the largest `hEff` of its in-chunk horizontal
     neighbours, and `hEff` is the column's `h`, or 128 for a column whose block 127 isn't clear;
   - `y < h` with light above 1 (light through water, leaves and ice);
   - `y = 1` when `h == 0` (it lights y 0);
   - every `y` with light above 1 in a column whose block 127 isn't clear;
   - all clipped to `y < maxHeight(heightMap)`, as today.
   Every left-out block has light 15 and only neighbours at 15 (or the block below the
   heightmap, which the column walk already set to what the spread would give), so the result
   is the same. Keep this reasoning as the method's comment.
4. **Block light seeded from the emission pass (~35 lines).** Replace the block half of
   `finish` with `ChunkLight.block(blocks, emission, positional, blockLight)`: zero the scratch,
   and in the emission pass write each emitter straight into the scratch and enqueue it when
   above 1 (the same seeds, in the same order, as the scan). If nothing emits, zero `blockLight`
   and return. Otherwise fill and pack. Removes the block unpack and the 32,768-block seed scan.
5. **Measure, then decide on part B.** Re-run `/lightbench` and record a JFR flight like the one
   above. Guess: `ac$finishLight` from 9.4% to 3–4% of main. Write the numbers into this
   plan. If it is under about 3% of main, stop here and ask whether part B is worth its ~170
   lines; otherwise go on.

Possible follow-ups, only if the bench still shows them: pack only the columns the block
spread touched (a 256-bit mask); pack the sky only between the lowest and highest y the spread
touched per column and `Arrays.fill` the rest.

## Plan B: off the main thread

6. **Split into snapshot, compute and apply, still synchronous (~80 lines).** New class
   `world/level/chunk/FinalLight`:
   - `static Snapshot take(LevelChunk chunk)`, main thread: copies `blocks` (32 KiB), builds
     the emission table and an opacity table (256 bytes, `min(Tile.lightBlock[id], 15)`), and
     records `sky = !hasCeiling`.
   - `static Result compute(Snapshot s)`, any thread: the vanilla heightmap loop into a new
     array (returns `minHeight` too), then `ChunkLight.sky` and `ChunkLight.block` into new
     arrays. Positional ids are not asked; their first occurrence sets `needsLevel` and stops.
   - `ExChunk.ac$applyLight(Result r)`, main thread: `System.arraycopy` the heightmap and both
     light arrays into the chunk's (`DataLayer.data` is final; keeping the objects means nothing
     else needs to know), set `minHeight`, `markUnsaved()`, clear `lightPending`, then
     `updateLightHash`, `setTilesDirty` and the border updates as today.
   - `ChunkLight` reads opacity from the passed table instead of `Tile.lightBlock`; output is
     unchanged (light never exceeds 15, so clamping the opacity doesn't change it). The
     clear-water option changes water's `lightBlock` on the main thread
     (`MixinGameOptions.updateWaterOpacity`), and a worker reading `Tile.lightBlock` meanwhile
     would mix both values.
   - `ac$finishLight` becomes `take`, `compute`, then `apply`, or today's path when
     `needsLevel`. Check with the scenes below that nothing changed.
7. **Compute on a worker; apply once per frame (~90 lines).**
   - Executor: `ACMod.CHUNK_LIGHT_EXECUTOR`, a single platform thread named
     `Chunk-Light-Worker` at `ACMainThread.WORKER_PRIORITY`. Not `WORLD_GEN_EXECUTOR`: its
     queue holds the generation backlog while flying, and light would wait behind it. One thread
     is plenty at a few hundred chunks per second and about 100 µs each (guess, from the
     bench), and the `ChunkLight` scratch stays one per thread.
   - `MixinChunk` gets `@Unique boolean lightInFlight` (not saved). `lightPending` stays true
     until apply, so the border rule (a pending neighbour does both sides later), the
     heightmap-only branch in `setTileAndData` and the saved `AcLightPending` all keep working
     unchanged. `finishLightAround` submits only chunks that are pending, not in flight and done
     decorating.
   - `MixinChunkCache` keeps an `ArrayDeque<CompletableFuture<FinalLight.Result>>` on the main
     thread. Submit with `CompletableFuture.supplyAsync(() -> FinalLight.compute(s), executor)`.
   - New `ExChunkCache.ac$applyFinishedLight()`, called first thing in `MixinWorld.updateLights`
     (through `this.chunkSource instanceof ExChunkCache`): while the head future `isDone()`,
     `join()` it (a failure is thrown on the main thread, not swallowed) and apply it if
     - the chunk is still the one in its cache slot and `loaded` (else drop it: it was
       unloaded and is saved as pending);
     - `Arrays.equals(snapshot.blocks, chunk.blocks)` (else clear `lightInFlight` and submit
       again; count these);
     - not `needsLevel` (else run the synchronous path).
     The border updates it queues then run in the same `updateLights` call.
   - `prepareLevel` (`MixinMinecraft`, the `ac$requestChunks(..., true)` loop): add
     `ExChunkCache.ac$awaitFinishedLight()`, which joins and applies everything in flight,
     before its `while (this.level.updateLights())`, so the first frame has finished light.
   - Show in-flight and resubmitted counts on the `W:` line while testing; drop them after.
   - Measure: JFR flight as above; `ac$finishLight`'s share should become the apply cost
     (copies, borders, dirty marking). Check `Chunk-Light-Worker`'s samples to see it keeps up.

## Open points

- **Modification counter:** there is none. `lightHash` counts light changes and `unsaved` is
  a flag. Comparing the snapshot with the live `blocks` at apply (`Arrays.equals`, vectorized,
  32 KiB; guess: about a microsecond) needs no hooks and ignores set-and-restore writes such as
  `setBlockIDWithMetadataTemp`. Metadata changes don't matter: only positional light reads
  metadata, and that path runs on the main thread. With palette sections (below) a per-chunk
  counter bumped in `ac$setTileAndData` is simpler; pick that then.
- **How often a result is stale:** unknown. Candidates are liquid flow and player edits at the
  generation edge. The resubmit count on the `W:` line answers it. If a chunk keeps changing,
  finish it synchronously after 3 tries (recommended; add only if the count shows it).
- **Rendering before apply:** meshes built in between use the temporary light, as for any
  pending chunk today, and apply marks them dirty. It may add mesh rebuilds for chunks that
  today would have finished before their first mesh; compare the mesh build count before and
  after if flights look busier. Step 5 of
  [../world/async-world-generation.md](../world/async-world-generation.md) (mesh only FINAL
  terrain) would hide it.
- **Memory:** about 64 KiB per chunk in flight (32 KiB of blocks, two 16 KiB light arrays).
  Expected in flight: a handful (guess). No bound unless the `W:` line shows a backlog.

## Things to keep working

- AC blocks with positional light; `ExBlock.neighborLit` and the player torch are render-time
  only and don't touch stored light.
- Dimensions with `hasCeiling`: no sky layer.
- Saves: same arrays, same `AcLightPending` flag. A chunk saved while in flight is saved as
  pending and finished again after loading.
- Chunk saves serialize the live arrays on a `World-IO-Worker` (`LevelChunkSaver`); apply
  copies into those arrays on the main thread as every light update already does.
- Mesh building copies light on the main thread (`LevelRegion.read`), and apply runs there,
  so nothing reads half-applied light.

## Depends on, conflicts with

- [Palette-compressed chunks](../world/palette-compressed-chunks.md), step "Light over sections", gives `ChunkLight`
  section-aware entry points. Steps 2–4 here change the same methods: whichever lands second
  rebases onto the other. After step 2 the sky above the heightmap is already one fill per
  column, so per-section skipping mostly saves the emission pass (6.6%) and the walk through
  translucent blocks. The snapshot in step 6 takes `blocks` through `ac$copyBlocks` once the
  palette plan's accessors exist, or copies sections once storage has switched;
  the stale check then uses a counter (see above).
- [Breadth-first light engine](breadth-first-light-engine.md) step 2 replaces the border
  updates' `LightUpdate` boxes, which is the 6.5% above. It doesn't need this plan, and this
  plan doesn't need its readable-while-written arrays (step 5 there).

## Check

- Bench (plan A): `/lightbench` reports 0 mismatching chunks at every step.
- Scenes, new world with Vanilla terrain and with AC Infinite: overhangs and tree shadows after
  fast flights; caves open to the sky; lava lakes and underground lava (block light); oceans
  and lakes (light through water, also with the clear-water option on); leaf canopies; a
  Nether visit (`hasCeiling`).
- Plan B also: place and break blocks in chunks just generated at the edge (stale results);
  save and quit during a fast flight, reload, and look at the chunks that were in flight.
- JFR, recorded with `./gradlew runClient --offline -PrunJvmArgs="-XX:+DebugNonSafepoints
  -XX:StartFlightRecording=filename=<dir>/x-%p.jfr,settings=profile,dumponexit=true,jdk.ExecutionSample#period=1ms"`
  and summarized with `java scripts/JfrProfile.java --buckets=20 <jfr> main 'ac$finishLight'`.
  Sample counts are not milliseconds (JFR samples a few threads per period), so compare shares
  of main between flights of the same length over new terrain.
- The 2026-12-17 per-chunk timing came from `0dd07a1f` (removed in `07ddaf67`); the bench
  replaces it.
