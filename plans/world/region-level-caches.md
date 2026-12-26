# Region-level chunk caches and culling

Give the world chunk cache and the render chunk cache coarser levels, starting with regions
of 32×32 chunks, the same as the McRegion files. Cull and allocate per region first, then
per finer level inside it. This replaces the wrap-around arrays sized for the worst case, and cuts the
per-frame work on the render side.

## Symptom

After the unload sweep ([chunk-cache-unloading.md](chunk-cache-unloading.md)), at
2026-12-19's settings:

- **World cache:** `W: 16507/65536`. 16.5k chunks loaded (about the load-distance square)
  in 65,536 slots, so three quarters of the array is empty.
- **Render cache:** `C: 7025/123008, F: 49218, O: 11049, E: 55716`. 123,008 render
  sections, of which 7,025 are drawn, 49,218 are outside the frustum, 11,049 are occluded
  and 55,716 are empty.
- **Main-thread time** (JFR 2026-12-19, 184 s, new world, render distance 64, self time):
  sorting all sections by distance is about 12.7% (`TimSort` 9.2%, `DistanceChunkSorter`
  3.5%), per-section frustum tests 6.2% (`isBoxInFrustumFully` 3.5%, `cubeInFrustum` 2.7%),
  `renderChunks` 2.7% and `checkOcclusionQueryResult` 2.5%. All of it scales with the
  section count, which the tree cuts.

## Cause (verified in code)

- `MixinChunkCache.resize()` makes the world array the next power of two of
  `2 × ofChunkLoadDistance()` wide, indexed by `x & mask`, `z & mask`.
- `MixinWorldEventRenderer.allChanged()` makes the render grid
  `renderDist × 8 × renderDist` sections (124 × 8 × 124 = 123,008), with every section
  allocated up front.
- `render()` sorts all of `sortedChunks` with `DistanceChunkSorter` whenever the camera
  moves more than `CHUNK_SORT_THRESHOLD`, and `renderChunks` walks every section each
  pass, to count it or to skip it. Frustum culling and occlusion queries are per section.
- The grid is a square, so its corners (about 21% of the area outside the inscribed
  circle) are always deep in fog.

## Plan

1. **Region level in the world cache.** Hold loaded chunks in regions of 32×32
   (a map of loaded regions, each with an array of 1024 chunk slots). A region is
   allocated when its first chunk loads and freed when its last chunk unloads. The unload
   sweep then walks regions, and can drop a whole region beyond the load distance at once.
   This also covers step 5 of [chunk-cache-unloading.md](chunk-cache-unloading.md), and
   `fits()` no longer has to accept chunks 255 away.
2. **A tree in the render cache** (detailed in [render-section-tree.md](render-section-tree.md)).
   A 32×32 region is too coarse to cull with on its own, so the render cache gets a hierarchy:
   root → region (32×32 chunk columns) → box (4×4×4 sections, 64 blocks a side) →
   section (16×16×16 blocks). In a 128-block-high world a region holds 8×8×2 boxes.
   Allocate a region's boxes and sections only while it's within the render distance, and
   free them when it leaves. Cull top-down against the frustum (and fog, below): a region's
   bounds first, then its boxes, then sections only in visible boxes. Sort regions and
   boxes by distance, and sections only inside visible boxes. Occlusion queries could run
   per box before per section. Open: whether the world cache needs the box level too, or
   only region → chunk column, since world chunks are whole columns.
3. **Don't render chunks deep in fog**, like modern Minecraft does. Skip a section, or a
   whole region, whose nearest point is beyond the fog end. It's one distance check, and
   at region level it removes the grid's corners in one go. To get right:
   - Use the fog end `MixinGameRenderer.setupFog` actually sets:
     `world.getFogEnd(renderDistance × fogEnd, partial)`, which maps can override, and the
     shorter fog of water, lava and thick fog (GL_EXP modes; pick a density cutoff).
   - Match the distance metric: fancy fog uses `GL_EYE_RADIAL_NV` (radial distance), but
     fast fog uses `GL_EYE_PLANE_ABSOLUTE_NV` (eye-plane distance, which is shorter than
     radial off-centre). A radial cull would wrongly clip chunks that fast fog still shows,
     so cull by eye-plane distance there, or only cull with radial fog.
   - Leave a margin of a section's half-diagonal so nothing visibly pops at the fog edge.

Step 3 can come first at section level, before regions exist: it's cheap and independent.
*Done at section level (2026-12-19):* `LevelRenderer.cull` hides a section whose nearest
corner is deeper than 1.2 × the frame's linear fog end, measured from the frustum's near plane
(eye depth, never more than the radial distance, so safe for both fog modes). `setupFog`
records the fog end; exponential fog (water, lava, thick fog) doesn't cull. At render distance
80 looking out from high up, sections drawn went from about 3,600 (factor 1.5) to 2,658
(factor 1.0). Culling at exactly the fog end shows a hard edge from high up: fully fogged
terrain is fog-coloured, but the background below the horizon is bluer. 1.5 shows a wide
band of fog-coloured terrain instead; 1.2 was picked in game.

## Check

`W:` capacity follows the loaded regions instead of the worst case. The `C:` line's total
drops to the sections inside the render distance, and corners never count as offscreen.
Frame time on the render thread (JFR or the profiler) for a flight at render distance 124,
before and after. Nothing visibly pops at the fog edge with fancy or fast fog, underwater,
or in a map with custom fog.
