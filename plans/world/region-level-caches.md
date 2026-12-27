# Region-level chunk caches and culling

Replace wrap-around chunk arrays sized for the worst case with regions of 32×32 chunks (as in McRegion
files), and cut per-frame work.

**Status:** the render side is done (steps 2 and 3); what is left there is in
[render-section-tree.md](render-section-tree.md). Left here: step 1.

## Steps

1. **Regions in the world cache.** A map of loaded regions, each with 1024 chunk slots, allocated with its
   first chunk and freed with its last. The unload sweep can drop a whole far region at once, and `fits()`
   no longer has to accept chunks 255 away.
   - Today
     [MixinChunkCache](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunkCache.java)
     has an array as wide as the next power of two of twice the load distance: `W: 16507/65536`
     (2026-12-19), three quarters empty.
   - Open: is a box level needed too, given that world chunks are whole columns?
2. **A tree in the render cache.** Done:
   [RenderSectionTree](../../src/main/java/dev/adventurecraft/awakening/client/renderer/RenderSectionTree.java).
3. **Don't render chunks deep in fog.** Done: `cull` in
   [MixinWorldEventRenderer](../../src/main/java/dev/adventurecraft/awakening/mixin/client/render/MixinWorldEventRenderer.java).
   - It uses eye depth from the near plane, which is safe for fast (eye-plane) and fancy (radial) fog.
     Exponential fog (water, lava, thick fog) doesn't cull.
   - It culls at 1.2 × the fog end, picked in game: 1.0 shows a hard edge from high up, 1.5 a wide band of
     fog-coloured terrain. At render distance 80 from high up, 1.5 drew about 3,600 sections and 1.0 drew
     2,658.

## Check

- Step 1: `W:` capacity follows the loaded regions.
- Unloading (`sweepFarChunks` and `evict` in MixinChunkCache), never checked; do it with step 1:
  - no needless saves or reloads at the edge (count unloads per second);
  - unloading inside a `finishChunksAround` 3×3 doesn't leave edge chunks light-pending forever;
  - nothing in rendering keeps an unloaded `LevelChunk`;
  - guess: entities in far chunks keep ticking, because `Level.tick(Entity)` only asks whether the chunks
    around them exist.
- Not checked: popping at the fog edge in a map with custom fog.
