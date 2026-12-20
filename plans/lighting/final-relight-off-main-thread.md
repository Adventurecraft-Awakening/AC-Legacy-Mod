# Final chunk relight: cheaper, then off the main thread

Part A makes `ac$finishLight` cheaper where it runs now, with the same output. Part B moves
what is left to a worker thread, if a profile after part A still says it's worth it.

## Today

As it was before plan A; steps 1–4 below changed how `ChunkLight` does it.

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

Each step's output must be bit-identical to the old code's; the bench in step 1 checks that.
Steps 1–4 are done (2026-12-20). The numbers come from `scripts/lightbench.sh "New World"
-Dac.lightbench.runs=3 -Dac.lightbench.radius=64`: a new Vanilla-terrain save, render distance
124, 30 s of flight along +x, then three benches 20 s apart over the 9.5–12k finished chunks
within 64 chunks. Each bench is the best of 5 rounds after a warm-up. The three runs agree
within 1 µs.

| After | µs per chunk (reference → new) | Change |
|---|---|---|
| 1 (bench) | 68.7 → 68.7 (the copies are the same code) | |
| 2 (column sky in the scratch) | 68.7 → 54.5 | −21% |
| 3 (sky seeds only where light can move) | 68.7 → 48.6 (50.4 in the run with the edge check) | −11% |
| 4 (block light seeded from emission) | 68.7 → 37.7 | −25% |
| All of plan A | 68.7 → 37.5 | −45% |

The bench times `ChunkLight.finish` only: not `recalcHeightmapOnly`, `updateLightHash`,
`setTilesDirty` or the border updates (9.2% of `ac$finishLight` in the flight above), and
positional light counts as 0. If `finish` was the other 90.8%, `ac$finishLight` drops from
9.4% to about 5.6% of main (a guess; step 5's flight measures it).

1. **Done: `ChunkLight.finish` and a bench.**
   - **1a (kept), `c7e6e0fe`:** `ChunkLight.finish(blocks, heightMap, emission, positional,
     sky, skyLight, blockLight)` with a nested `PositionalLight`. `59856e58` moved the emission
     table to `ChunkLight.emissionTable()` as well, so the bench can build it.
   - **1b (temporary), `f6f68a40` and `3e3e7116`:** `ChunkLightReference` (a copy of
     `ChunkLight` as of 1a), `ChunkLightBench`, `/lightbench [rounds]` in `ServerCommands`, a
     `ChunkLightBench.autoTick` call at the top of `MixinMinecraft.tick`, and
     `scripts/lightbench.sh`. The bench recomputes each chunk's heightmap as
     `recalcHeightmapOnly` does instead of copying it. It also compares an edited copy of each
     chunk, with blocks at y 127 and columns open down to y 0 or 1 (glass or leaves at y 0),
     because generated terrain hardly has those columns. Dropping the y 1 seed of step 3 made
     every edited chunk mismatch, so the check catches that case.
     `scripts/lightbench.sh <template map> [-D…]` runs it with nobody at the keyboard: it
     creates map and save `lightbench` (from the template's `level.dat`), flies, logs
     `lightbench:` lines and stops the game. Revert `3e3e7116` and `f6f68a40` once step 5 is
     measured (the map `maps/lightbench` and save `run/saves/lightbench` are leftovers to
     delete then).
2. **Done, `c4ef2c5a`: `ChunkLight.sky(blocks, heightMap, skyLight)`.** It replaces
   `columnSky` and the sky `spread`. Per column, an `Arrays.fill` of 15 from `max(h, 1)` up,
   then the walk down from `h - 1`; a column with a non-clear block at y 127 walks from the
   top. Then seeds, fill and pack, without the unpack.
3. **Done, `66dfe6c4`: seeds only where sky light can move** (`seedSky`; the reasoning is its
   comment). One correction to the plan: y 1 needs a seed when `h <= 1`, not only `h == 0`.
   The walk never lights y 0, so with `h == 1` and a block at y 0 that lets light through
   (leaves, say), y 1 is what raises it.
4. **Done, `ad74ae3b`: `ChunkLight.block`.** Emitters go straight into the scratch and the
   queue; a chunk with no emitters zeroes its block light. `setNibble` had no callers left
   and is gone.
5. **Measure, then decide on part B.** Bench numbers are above. Still to do: record a JFR
   flight like the one above and write `ac$finishLight`'s share of main here. If it is under
   about 3% of main, stop and ask whether part B is worth its ~170 lines; otherwise go on.

Done alongside plan A:

- **`6e991a11`:** `spreadSkyLightBeforeLoad` (generation, worker threads) uses
  `ChunkLight.sky`. `recalcHeightmap` has just written the column light into an empty
  layer, so the result is the same: 11,000 generated chunks matched a temporary in-game
  comparison against the old path. Not timed. `52657979` then dropped `ChunkLight.spread`,
  which had no callers left.
- **`2f01682e`:** `recalcHeightOnly` (light-pending `setTileAndData`) no longer keeps
  `minHeight`. Nothing reads `LevelChunk.minHeight` (vanilla or mod), and chunks loaded from
  disk never had it set. The full rescan was about a quarter of `setTileAndData`.
- **Heightmap off-by-one at y 127 fixed, then `recalcHeightmapOnly` dropped from
  `ac$finishLight`.** `recalcHeightmapOnly` and `recalcHeightmap` scanned from y 127 and never
  looked at block 127, while `recalcHeight` gives such a column 128. In a first check, 30 of
  17,000 pending chunks had a heightmap the call would change. `b92027bf` starts the scans at
  128 (removing the dark band under a block at y 127; generation changes in those rare columns,
  since decoration reads the heightmap). `78cbdc7d` first clamps `MapItem.update`'s heightmap
  read, the one reader that indexed the chunk array at the height. After the fix, the check
  found 0 of 14,000 differing, and `42f9fa9f` replaced the call with `markUnsaved()`.
  `a4606fd0` then seeds the sky from the heightmap alone (no `skyTop`, no clip to the highest
  column). That clip also kept y 0 dark in a chunk open down to y 1 or 0 everywhere; that
  corner is now lit. The bench reference gets the fixed heightmap and still matches bit for
  bit: 0 mismatching, 68.0–69.1 vs 37.1–37.9 µs/chunk.

Possible follow-ups, only if a profile still shows them: pack only the columns the block
spread touched (a 256-bit mask); pack the sky only between the lowest and highest y the spread
touched per column and `Arrays.fill` the rest; skip vanilla's own column walk in
`recalcHeightmap` during generation, which `ChunkLight.sky` now repeats.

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
