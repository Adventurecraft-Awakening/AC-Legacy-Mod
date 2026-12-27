# Render section tree

Step 2 of [region-level-caches.md](region-level-caches.md): hold the renderer's sections in a tree
of regions, boxes and sections, and cull and sort down it instead of over every section.

**Status:** the tree, the cull and sort down it, and the air-section skip are done. Left, in order:
query occluded sections less often, check GPU load, then world cache regions.

## Next

- **Query occluded sections less often.** An occluded section is queried again as soon as its result
  comes back, and these are nearly all of the section queries. See `render` in
  [MixinWorldEventRenderer](../../src/main/java/dev/adventurecraft/awakening/mixin/client/render/MixinWorldEventRenderer.java).
- **Check GPU load** by sampling `ioreg`'s GPU utilization during a run, to learn whether the GPU or
  the driver's CPU side is the limit.
- **World cache regions:** step 1 of [region-level-caches.md](region-level-caches.md).

## Done

Layout: region (32×32 section columns, 8×2×8 boxes) → box (4×4×4 sections) → section (16³). The
world is 8 sections high. Sections keep their world position for life.

1. **Tree and allocation:**
   [RenderSectionTree](../../src/main/java/dev/adventurecraft/awakening/client/renderer/RenderSectionTree.java).
   Box columns are allocated within the render radius and freed one box beyond it (no rebuilds seen
   flying back and forth over the edge).
2. **Cull and sort down the tree:** `cull` in MixinWorldEventRenderer; `classifyBox` in
   [MixinCamera](../../src/main/java/dev/adventurecraft/awakening/mixin/client/util/MixinCamera.java) and
   [MixinFrustum](../../src/main/java/dev/adventurecraft/awakening/mixin/client/util/MixinFrustum.java).
   Each box sorts its own sections; box and section sorts together cost 0.0–0.09 ms per frame, so
   fixed octant orders weren't needed.
3. **Skip all-air sections:**
   [AirSections](../../src/main/java/dev/adventurecraft/awakening/world/level/chunk/AirSections.java),
   `ac$buildIfAir` in
   [MixinClass_66](../../src/main/java/dev/adventurecraft/awakening/mixin/MixinClass_66.java).
   About a third of sections are all air. No flag is set during play, so a section dug out to air is
   still meshed; palettes would give that for free later. A 1 min flight skipped 31k of 146k
   rebuilds.

Draw order hardly matters: `renderChunks` buckets meshes by texture, so the sort only decides
occlusion batching and front-to-back order within a texture. Water is drawn front to back too.

## Later (proposals, not scheduled)

- **Occlusion queries per box.** Parked: `archive/occlusion-per-box` (`82429a6d`). It looked right in game,
  but over a 108 s flight at render distance 64 saved at most 13% of query draws per frame (40 box
  queries, 5,212 section queries, 830 sections skipped). Usually only 0–22 of ~500 boxes are hidden
  whole (guess: lower boxes under solid ground; camera height and pitch weren't logged).
- **Fewer, larger GL buffers:** 75,614 buffers took 4.5 GiB at render distance 124, about one per
  mesh, each its own bind and draw. `archive/mesh-arena` (`dcaed1f9`, WIP, not measured) packs a box's
  meshes into a few large buffers; it waits for the move off legacy GL.
- **Keep meshes when only the render distance changes:** allocate or free edge boxes instead of
  `allChanged` (the `TODO` in `render`).
- **Pool sections** if JFR shows allocation churn while flying.
- **Remove the vanilla constructor's display lists:** `chunkLists` (64³ × 3) is never drawn.

## Measuring

Record a JFR flight after each step (recipe in
[async-world-generation.md](async-world-generation.md)): new world, render distance 64, about
3 minutes in a straight line, then a minute turning in place. Compare the main thread's self time of
`cull`, `renderChunks` and `checkOcclusionQueryResult`. Flights are flown by hand, so compare
milliseconds as well as shares, and note the `C:` line at a fixed spot.

Main-thread ms per second of recording, including callees; baseline flight vs one after step 2
(241 s, new world, section counts not noted):

| Method | Baseline | Tree |
|---|---|---|
| main thread, all | 360 | 174 |
| `LevelRenderer.render` + `cull` | 115 | 43 |
| `Arrays.sort` | 49 | 1.7 |
| `cull` | 31 | 25 |
| `renderChunks` | 23 | 13 |
| `checkOcclusionQueryResult` | 9.5 | 4.1 |

- Later `cull` cuts (box-level fog test, skip mask for empty sections): 25.4 → 16.3 ms per second of
  flight; standing at render distance 124 (about 110k sections), 0.81–1.08 → 0.47–0.67 ms per frame.
- Render distance 124, last minute of a flight, JFR native samples: the main thread is in GL calls
  about two thirds of the time. `glDrawElements` for chunk meshes 51%, `glDrawArrays` from
  `Tesselator.end` 28% (nearly all occlusion query boxes, one immediate-mode draw per section
  query), `glBindBuffer` 8%.
