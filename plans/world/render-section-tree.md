# Render section tree

Step 2 of [region-level-caches.md](region-level-caches.md): replace the renderer's wrap-around
grid of sections with a tree of regions, boxes and sections, then cull and sort down that tree
instead of over every section. Symptom and baseline numbers are in the parent plan.

## How it works now (verified in code)

- **Grid:** `allChanged()` makes `renderDist × 8 × renderDist` sections (124 × 8 × 124 =
  123,008), all allocated up front, stored twice: `chunks` (by grid index) and `sortedChunks`.
- **Moving:** vanilla's `resortChunks` wraps the grid around the camera: sections that fall off
  one side are `setPos`-ed to the other, which resets their meshes and marks them dirty. It runs
  when the camera has moved `ofPreloadedChunks × 64` blocks (every 5.7 blocks with no preload).
- **Dirtying:** vanilla's `setDirty(x0, y0, z0, x1, y1, z1)` (from `tileChanged`,
  `setTilesDirty`) maps world sections to grid slots by modulo, so a block change far away
  dirties whichever section currently holds that slot. `skyColorChanged` walks `chunks` too.
- **Per frame:** `cull` frustum-tests every non-empty section (`cubeInFrustum`, then
  `isBoxInFrustumFully` with fancy occlusion, then the fog-depth test). `render` sorts all of
  `sortedChunks` by distance once the camera moves 5.7 blocks, then each pass walks all of it:
  `renderChunks` to count and draw, and with occlusion the stepped batches over the whole array.
- **Draw order hardly matters:** `renderChunks` buckets meshes by texture before drawing, so the
  sorted order only decides occlusion batching (and front-to-back order within a texture). The
  water pass is drawn front to back too, so there is no back-to-front order to keep.
- **`visible` is read in three places:** `getRenderList`, the occlusion loop and the rebuild
  priority in `selectChunksToRebuild`.
- **Occlusion query ids** come from 262,144 ids that vanilla's constructor generates
  (`occlusionCheckIds`), taken by grid index.

## Layout

World height is 128 blocks, so 8 sections.

| Level   | Size                                  | Children        |
|---------|---------------------------------------|-----------------|
| region  | 32 × 32 section columns (512 blocks)  | 8 × 2 × 8 boxes |
| box     | 4 × 4 × 4 sections (64 blocks a side) | 64 sections     |
| section | 16 × 16 × 16 blocks (vanilla `Chunk`) | –               |

- A new `RenderSectionTree` class (in `client/renderer/`) holds a `Long2ObjectOpenHashMap` of
  regions keyed by region x/z. A region holds `RenderBox[128]`, null where nothing is
  allocated. A box holds its 64 sections, its AABB, its centre and its cull state. The mixin
  calls the tree, so `MixinWorldEventRenderer` doesn't grow much.
- Lookup by section coordinates: region map, then box index, then section index. `setDirty`
  uses it, and a section that isn't allocated is skipped: it gets built dirty when its box is
  allocated.
- Sections keep their world position for life: no `setPos` after construction, no wrapping.

## Steps

1. **The tree and its allocation, with the flat sort and cull kept.** *Done (2026-12-19).*
   - `RenderSectionTree` allocates a box column (two boxes) when its nearest point is within
     the render radius (`ofChunkRenderDistance() / 2` sections, horizontally from the camera)
     and frees it once it is more than one box beyond that, so flying back and forth over the
     edge doesn't rebuild the same boxes. The renderer updates it when the camera enters
     another section column; that replaced `resortChunks` and the `prevRepos` and preload logic.
   - Freeing `delete()`s the sections (meshes freed, late builds dropped by `onReset`) and
     returns their query ids to a free list taken from `occlusionCheckIds`; running out throws.
     `selectChunksToRebuild` drops deleted sections (`level == null`) from `pendingChunks`.
   - `setDirty` is overwritten to look sections up in the tree. `chunks` (in tree order) and
     `sortedChunks` are flat arrays of the allocated sections, rebuilt when the tree changes;
     sections that stay keep their sorted order and new ones are appended. So `cull`,
     `skyColorChanged`, `updateAllTheRenderers`, `setAllRenderersVisible` and `doReset` work
     unchanged; step 2 moves them onto the tree.
   - **Checked in game:** no holes or stale sections flying out and back, `C:` as expected.
   - **Measured** (temporary per-frame timing, same world and flight, grid 64 sections across):
     the circle saves little at this distance. Boxes on the edge count whole and freeing waits
     a box, so sections went 32,768 → 29,824 standing still and 32.4–33.7k flying (the
     earlier 80% estimate ignored both). `cull` stayed at 0.5–0.7 ms per frame. Each sort got
     about 18% slower (~4.5 ms vs ~3.8 ms), probably because each column crossing appends
     ~1,000 unsorted sections for TimSort to merge; step 2 removes the global sort.

2. **Cull and sort down the tree.** *Done (2026-12-19).*
   - The tree holds no floats: boxes and regions keep their minimum corner as `long` block
     coordinates and their sizes are constants. `ExCameraView.classifyBox` and
     `isBoxBeyondDepth` take `long` corners and make them camera-relative `double`s for the
     frustum; `ExFrustum.classifyBox` returns outside, partial or inside (inside means all 6
     planes, far plane included, so every section of an inside box passes both
     `cubeInFrustum` and `isBoxInFrustumFully`).
   - `cull` updates the tree, sorts boxes by `long` squared distance from the camera's block
     when the tree changed or the camera moved past `CHUNK_SORT_THRESHOLD`, then classifies
     regions, boxes in sorted order, and sections only in partial boxes, with the fog-depth
     test at each level. A box sorts its own sections when it is in view in a newer sort
     epoch. A box leaving the view clears its sections' `visible` once and marks them not
     occluded, so they draw on return until a new query says otherwise. Dirty empty sections
     are still culled, since `visible` sets their rebuild priority.
   - `cull` writes the list of visible, non-empty sections that `render`, `renderChunks` and
     the occlusion batches walk; `sortedChunks` is gone. `cull` counts total, offscreen and
     empty for the `C:` line (`E:` now only within boxes in view; `F:` counts culled boxes
     whole). `chunks` stays a flat array in tree order for `skyColorChanged`, `doReset` and
     the others.
   - **Checked in game:** nothing popping at the screen or fog edges, no flicker turning back.
   - **Measured** (same temporary timing; `cull` now includes the tree update and every sort):
     standing, 29,824 sections, 0.31–0.39 ms per frame against 0.70–0.84 for the baseline's
     `cull` at 32,768. Flying, at ~49k sections (render distance raised mid-run), 0.48–0.81 ms
     against the baseline's 1.5–2.4 ms of `cull` plus sort at 32,768. Box sorts take
     0.004–0.023 ms per frame. 10–30% of sections end up on the visible list. Not timed:
     `renderChunks` and the occlusion batches, which now walk only that list.
3. **Skip sections that are all air.** *Done (2026-12-20).* About a third of
   sections hold only air (the chunk census), and a rebuild of one read its 20³ region and
   meshed it for an empty result. When a chunk is put in the cache, `AirSections.find` flags its
   all-air sections; writing any other id into one clears its flag (`setTileAndData`,
   `setBlockIDWithMetadataTemp`, `setBlocksAndData`). Nothing sets a flag during play, so a
   section dug out to air is meshed as before; palettes would give that for free later. A
   rebuild of a flagged section (`ac$buildIfAir`, from `updateDirtyChunks` and `ac$rebuild`)
   deletes its meshes, marks it built and empty, and takes a build number so an older build in
   flight is dropped. A chunk not loaded yet is read as before, since loading its neighbours may
   decorate into it; `ac$finishLight` marks the area dirty again after decoration anyway.
   - **Before it** ("Register tile entities with the section that holds them"): a section
     registered the tile entities of its 2-block margin
     too, so an entity near a border was in the global render list up to eight times, and a
     `removeAll` from one section took out the neighbours' entries.
   - **Checked** in a 1 min flight with a temporary check: 31k of 146k rebuilds skipped; 7.7k
     skipped sections meshed anyway all came out empty with no tile entities; 21 stones placed
     in skipped sections cleared their flags and were meshed.
   - **Measured** (2 min flights, debug screen closed): the light and id copies of
     `LevelRegion.read` 535 → 404 main-thread samples, `ac$readWorldData` 17.7 → 16.1% of the
     main thread (mostly generation, which varies between flights), mesh workers 15.5k → 14.6k
     samples. Finding the air sections costs about 0.01%.

## Later (proposals, not scheduled)

- **Occlusion queries per box** before per section, as the parent plan suggests. *Parked
  (2026-12-19), on branch `occlusion-per-box` (`82429a6d`).* Each query draws its box with
  its own immediate-mode call, 28% of the main thread's native time at render distance 124.
  A box in view is queried before its sections, and while it is occluded none of its
  sections is queried or drawn. It looked right in game, but over a 108 s flight at render
  distance 64 it saved at most 13% of query draws per frame: 40 box queries, 5,212 section
  queries, 830 sections skipped. Few boxes are hidden whole (usually 0–22 of ~500); the
  ones that are are probably lower boxes (y 0–63) under solid ground (a guess: the
  counters didn't log camera height or pitch). Nearly all of the section queries are for
  sections already found occluded, which are queried again as soon as their result comes
  back; querying those less often would go after the larger cost.
- **Fewer, larger GL buffers:** the HUD showed 75,614 buffers taking 4.5 GiB at render distance
  124, about one per mesh (a section has one per texture and layer); each is its own bind and
  draw. Packing meshes into shared buffers would be its own plan.
- **Keep meshes when only the render distance changes:** with allocation by radius, a change
  only allocates or frees boxes at the edge. That removes the `TODO` in `render` that calls
  `allChanged` on every change.
- **Pool sections** if JFR shows allocation churn from boxes created and freed while flying.
- **Remove the vanilla constructor's display lists:** it still makes `64³ × 3` lists
  (`chunkLists`) that nothing draws.

## Measuring

Record a JFR flight after each step, the way
[async-world-generation.md](async-world-generation.md) describes: a new world, render distance
64, about 3 minutes in a straight line, then a minute turning in place.

**Baseline** (the 184 s flight of the parent plan, on the build with "Draw the sky's dark disc
only below the horizon"; the render path is unchanged since). Share of main-thread samples, including callees:

| Method | Main | Within it |
|---|---|---|
| `LevelRenderer.render` | 23.5% | `Arrays.sort` 13.6% of main, `renderChunks` 3.5%, `checkOcclusionQueryResult` 2.6%, `resortChunks` 1.1% |
| `LevelRenderer.cull` | 8.5% | `Chunk.cull` 81%, `Chunk.isEmpty` 15% |
| `renderChunks` (both callers) | 6.5% | `Textures.loadTexture` 55% |

`renderChunks` looked up the three terrain textures by name on every call, and with occlusion
on it's called once per batch: 3.6% of main. They are now looked up once per `render` call.

**After step 2 and the texture ids** (JFR, 241 s, new world). Flights flown by hand differ, and
the section count of either flight wasn't noted, so compare milliseconds of main-thread samples
per second of recording, including callees:

| Method | Baseline | Tree |
|---|---|---|
| main thread, all | 360 | 174 |
| `LevelRenderer.render` + `cull` | 115 | 43 |
| `Arrays.sort` | 49 | 1.7 (box and in-box sorts, in `cull`) |
| `cull` | 31 | 25 |
| `renderChunks` | 23 | 13 |
| `Textures.loadTexture` | 13.9 | 0.15 |
| `checkOcclusionQueryResult` | 9.5 | 4.1 |

What was left in `cull` was per section in boxes in view: `Chunk.cull` 29%, `Chunk.isEmpty`
18% (a pointer chase per section), the per-section fog test 9%. Two cuts followed, measured
together: boxes within the fog depth skip the section fog test ("Skip the section fog test in
boxes within the fog depth"), and each box keeps a 64-bit mask of its empty, clean sections
that `cull` skips without touching ("Skip empty render sections by a mask per box").
Standing still at render distance 124 (about 110k sections, similar visible and empty counts),
`cull` went from 0.81–1.08 to 0.47–0.67 ms per frame. In JFR, `cull` went from 25.4 to 16.3 ms
per second of flight, `isEmpty` from 18% to 6% of it, and the fog test no longer shows.
`renderChunks` is 76% self, in its loop over the visible list and the meshes it buckets by
texture.

**At render distance 124 the main thread is in GL calls** for about two thirds of the time
(JFR native samples, last minute of the flight): `glDrawElements` for chunk meshes 51%,
`glDrawArrays` from `Tesselator.end` 28%, nearly all from the occlusion query boxes (one
immediate-mode draw per section query), `glBindBuffer` 8%. Whether the GPU or the driver's CPU
side is the limit isn't known; sampling `ioreg`'s GPU utilization during a run would tell. Compare the main thread's self time (`scripts/JfrProfile.java`) of `TimSort`,
`DistanceChunkSorter`, `cubeInFrustum`, `isBoxInFrustumFully`, `LevelRenderer.cull`,
`renderChunks` and `checkOcclusionQueryResult`. Since every flight is flown by hand, compare
their milliseconds per frame as well as their share of main, and note the `C:` line at a fixed
spot.

## Settled questions

- Free a box one box (64 blocks) beyond the render radius: no rebuilds seen flying back and
  forth over the edge.
- Each box sorts its own 64 sections when in view in a newer sort epoch; the box and section
  sorts together cost 0.0–0.09 ms per frame, so fixed octant orders weren't needed.
