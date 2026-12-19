# Region-level chunk caches and culling

Give the world chunk cache and the render chunk cache a coarser level: regions of 32×32
chunks, the same as the McRegion files. Cull and allocate per region first, then per chunk
inside it. This replaces the wrap-around arrays sized for the worst case, and cuts the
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
2. **Region level in the render cache.** Group render sections by region (32×32 chunks ×
   8 sections high). Allocate sections only in regions within the render distance, and
   free them when a region leaves it. Cull a region's bounding box against the frustum (and
   fog, below) before looking at its sections; sort regions by distance, and only sort
   sections inside visible regions.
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

## Check

`W:` capacity follows the loaded regions instead of the worst case. The `C:` line's total
drops to the sections inside the render distance, and corners never count as offscreen.
Frame time on the render thread (JFR or the profiler) for a flight at render distance 124,
before and after. Nothing visibly pops at the fog edge with fancy or fast fog, underwater,
or in a map with custom fog.
