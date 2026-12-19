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

2. **Cull and sort down the tree.** (~200 lines)
   - Add `ExFrustum.classifyBox`, returning outside, partial or inside in one pass over the 6
     planes. It uses the planes the way `cubeInFrustum` and `isBoxInFrustumFully` do (inside
     needs only the 4 side planes).
   - `cull`: test each region's AABB, then the boxes of regions that aren't outside, then
     sections only in partial boxes. Every section of an inside box is visible and fully in the
     frustum (`isInFrustrumFully`) without a test. Apply the fog-depth test
     (`isBoundingBoxBeyondDepth`, 1.2 × the fog end) to regions and boxes as well: a box
     beyond it is culled whole.
   - Keep `visible` right without walking every section each frame: when a box goes from
     visible to culled, clear its sections' `visible` once; culled boxes are skipped after that.
   - Sort boxes (all regions together, ~1,500 of them) by distance when the camera passes
     `CHUNK_SORT_THRESHOLD`, as now, and sort each box's 64 sections at the same time.
   - `cull` writes a per-frame list of the sections to walk: visible, and non-empty or not yet
     compiled, in box order then section order. `render`, `renderChunks` and the occlusion
     batches walk that list instead of `sortedChunks`, and `sortedChunks` goes away. The `C:`
     counters add up per box (a culled box adds its section count to `F:` in one go).
   - The occlusion batch sizes (`vizStep` 30, growing by `vizOffset`) were tuned over all
     sections; over visible ones each batch holds more visible sections. Compare `O:` and
     frame rate with occlusion on before and after, and shrink the steps if fewer get occluded.
   - **Check:** `TimSort` and `DistanceChunkSorter` are gone from the profile;
     `cubeInFrustum` and `isBoxInFrustumFully` drop to sections in partial boxes;
     `renderChunks` and `checkOcclusionQueryResult` scale with what's visible. No sections
     popping at the screen edges or at the fog edge, with fast and fancy fog and with
     occlusion on and off.

## Later (proposals, not scheduled)

- **Occlusion queries per box** before per section, as the parent plan suggests.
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

**Baseline** (the 184 s flight of the parent plan, on `b15f9a35`; the render path is unchanged
since). Share of main-thread samples, including callees:

| Method | Main | Within it |
|---|---|---|
| `LevelRenderer.render` | 23.5% | `Arrays.sort` 13.6% of main, `renderChunks` 3.5%, `checkOcclusionQueryResult` 2.6%, `resortChunks` 1.1% |
| `LevelRenderer.cull` | 8.5% | `Chunk.cull` 81%, `Chunk.isEmpty` 15% |
| `renderChunks` (both callers) | 6.5% | `Textures.loadTexture` 55% |

`renderChunks` looks up the three terrain textures by name on every call, and with occlusion on
it's called once per batch: 3.6% of main. Caching the ids is a separate fix of a few lines. Compare the main thread's self time (`scripts/JfrProfile.java`) of `TimSort`,
`DistanceChunkSorter`, `cubeInFrustum`, `isBoxInFrustumFully`, `LevelRenderer.cull`,
`renderChunks` and `checkOcclusionQueryResult`. Since every flight is flown by hand, compare
their milliseconds per frame as well as their share of main, and note the `C:` line at a fixed
spot.

## Open questions

- Is one box (64 blocks) of margin before freeing right, or should freeing wait longer?
- Sort each box's 64 sections, or use one of 8 fixed orders picked by the camera's octant
  relative to the box? Sorting first, since it's simpler; the fixed orders only if it shows
  up in the profile.
