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

1. **The tree and its allocation, with the flat sort and cull kept.** (~250 lines)
   - Allocate a box when its nearest column is within the render radius
     (`ofChunkRenderDistance() / 2` sections, horizontal distance from the camera). Free it when
     it is more than one box beyond that, so flying back and forth over the edge doesn't
     rebuild the same boxes. Re-check when the camera enters another section column; that
     scans the ~1,000 box columns in the radius's square and replaces `resortChunks` and the
     `prevRepos` and preload logic.
   - Freeing a box `delete()`s its sections (meshes freed, late builds already dropped by
     `onReset`) and returns their query ids to a free list taken from `occlusionCheckIds`.
     Running out of ids throws. `selectChunksToRebuild` drops deleted sections
     (`level == null`) from `pendingChunks` while it scans, so they don't take rebuild slots.
   - Overwrite vanilla's `setDirty` and `skyColorChanged`, and move `allChanged`,
     `updateAllTheRenderers`, `setAllRenderersVisible`, `doReset` and `cancelOnNull` onto the
     tree. Vanilla's `chunks` stays null and nothing calls `resortChunks`.
   - `sortedChunks` becomes a flat array of the allocated sections, rebuilt when allocation
     changes, and is sorted and culled as today. This step only changes the square to a circle.
   - **Check:** the `C:` total drops to about 80% (the circle's share of the square is 79%, plus the boxes
     on its edge); no holes
     or stale sections when flying out and back; block edits, sky colour changes, render
     distance changes and leaving a world all still work. Sort and cull time should drop by
     about the same share.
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

Before step 1, record a JFR flight on the current tip (`6c00ba17`), the way
[async-world-generation.md](async-world-generation.md) describes: a new world, render distance
64, about 3 minutes in a straight line, then a minute turning in place. Do the same after each
step. Compare the main thread's self time (`scripts/JfrProfile.java`) of `TimSort`,
`DistanceChunkSorter`, `cubeInFrustum`, `isBoxInFrustumFully`, `LevelRenderer.cull`,
`renderChunks` and `checkOcclusionQueryResult`. Since every flight is flown by hand, compare
their milliseconds per frame as well as their share of main, and note the `C:` line at a fixed
spot.

## Open questions

- Is one box (64 blocks) of margin before freeing right, or should freeing wait longer?
- Sort each box's 64 sections, or use one of 8 fixed orders picked by the camera's octant
  relative to the box? Sorting first, since it's simpler; the fixed orders only if it shows
  up in the profile.
