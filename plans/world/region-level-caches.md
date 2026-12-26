# Region-level chunk caches and culling

Give the world and render chunk caches coarser levels, starting with regions of 32×32 chunks (as in
McRegion files), to replace wrap-around arrays sized for the worst case and cut per-frame work.

**Status:** the render side is done (steps 2 and 3). Left: regions in the world cache (step 1).

## Steps

1. **Region level in the world cache.** Hold loaded chunks in regions of 32×32: a map of loaded
   regions, each with 1024 chunk slots, allocated with its first chunk and freed with its last. The
   unload sweep walks regions and can drop a whole region beyond the load distance at once.
   `fits()` no longer has to accept chunks 255 away.
   - Today:
     [MixinChunkCache](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunkCache.java),
     an array whose width is the next power of two of twice the load distance. `W: 16507/65536`
     (2026-12-19, after the unload sweep): three quarters empty.
   - Open: does the world cache need the box level too, or only region → chunk column, since world
     chunks are whole columns?
2. **A tree in the render cache.** Done:
   [RenderSectionTree](../../src/main/java/dev/adventurecraft/awakening/client/renderer/RenderSectionTree.java),
   details and remaining work in [render-section-tree.md](render-section-tree.md).
3. **Don't render chunks deep in fog.** Done for regions, boxes and sections: `cull` in
   [MixinWorldEventRenderer](../../src/main/java/dev/adventurecraft/awakening/mixin/client/render/MixinWorldEventRenderer.java).
   - Eye depth from the near plane, so it is safe for both fast (eye-plane) and fancy (radial) fog.
     Exponential fog (water, lava, thick fog) doesn't cull.
   - Cull at 1.2 × the fog end, picked in game: at exactly the fog end there is a hard edge from
     high up, at 1.5 a wide band of fog-coloured terrain.
   - Render distance 80, from high up (2026-12-19): sections drawn went from about 3,600 (factor
     1.5) to 2,658 (factor 1.0).

## Render baseline before steps 2 and 3 (2026-12-19)

- `C: 7025/123008, F: 49218, O: 11049, E: 55716`.
- JFR, 184 s, new world, render distance 64, main-thread self time: sorting sections about 12.7%
  (`TimSort` 9.2%, `DistanceChunkSorter` 3.5%), per-section frustum tests 6.2%
  (`isBoxInFrustumFully` 3.5%, `cubeInFrustum` 2.7%), `renderChunks` 2.7%,
  `checkOcclusionQueryResult` 2.5%.

## Check

- Step 1: `W:` capacity follows the loaded regions instead of the worst case.
- Unloading (`sweepFarChunks` and `evict` in MixinChunkCache), never checked and worth doing with
  step 1:
  - unloads per second at the edge: no needless saves or reloads;
  - unloading in the middle of a `finishChunksAround` 3×3 neighbourhood doesn't leave edge chunks
    light-pending forever;
  - nothing in rendering keeps a reference to an unloaded `LevelChunk`;
  - guess: entities in far chunks keep ticking, because `Level.tick(Entity)` only asks whether the
    chunks around them exist.
- Render side, not recorded here: frame time for a flight at render distance 124, before and after;
  no popping at the fog edge with fast fog, underwater or in a map with custom fog.
