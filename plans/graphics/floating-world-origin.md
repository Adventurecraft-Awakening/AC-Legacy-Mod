# Terrain jitter and gaps far from the origin

Do this when the renderer moves to modern OpenGL with our own shaders.

## Symptom

At X ≈ -12,712,872 (2026-12-16 screenshot), terrain shows a grid of seams between blocks.
Thin geometry (snow layers, slabs) snaps to whole-block heights or edges, and the view
probably jitters as the camera moves. At 87 fps it isn't a performance problem, only a
visual one.

## Cause

- Chunk meshes store **world-absolute** positions as `GL_FLOAT`. `LevelRegion.forEach`
  passes `x + origin.x()` to `tesselateInWorld`, so these absolute positions go into
  `MemoryTesselator` with no per-chunk offset. `ChunkMesh.draw` sets
  `glVertexPointer(3, GL_FLOAT, ...)`.
- `MixinWorldEventRenderer.renderChunks` draws every chunk under one
  `glTranslated(-cameraX, -cameraY, -cameraZ)`. The fixed-function modelview matrix is
  float on the driver side, so the double doesn't help.
- In [2^23, 2^24) = [8,388,608, 16,777,216) a float can only hold whole numbers (ulp = 1).
  Every vertex coordinate and the camera translation round to whole blocks. The big
  vertex value and the big translation cancel in float, which leaves errors of about one
  block. Those errors show up as the seams.
- Precision degrades gradually before this, too. ulp is 1/16 at 1M (2^20) and 1/128
  at 65k, so some shimmer may already show at far smaller distances.

## Fix with shaders

1. Build chunk vertices **relative to the chunk origin** (0..16 plus padding). They then
   fit in small types, for example `u16`/`snorm16` positions in a compact vertex format,
   which also shrinks VBOs (see "GL Buffers" in the F3 screen).
2. For each chunk, upload `chunkOrigin - cameraPos` as a uniform, computed in **double
   on the CPU** and only then cast to float. The vertex shader computes
   `view_rotation * (local + chunkOffset)`. Every value stays small, so precision no
   longer depends on world position.
3. Pass the camera rotation separately from its translation, so the view matrix never
   holds large values.
4. Do the same for everything else drawn in world space: entities, tile entities,
   particles, the selection box, `AC_MapEditing` previews, and sky/clouds/weather.
   Many of these already subtract the camera position in double on the CPU, like vanilla
   does. Check each one rather than assuming.

## Interim fix without shaders (if needed sooner)

Vanilla b1.7.3 did the same thing with chunk-relative vertices plus a per-chunk
`glTranslatef` relative to a render origin near the camera. We could:
`glPushMatrix` → `glTranslated(chunkOrigin - camera)` → draw → `glPopMatrix` for each
mesh, with `MemoryTesselator.offset(-chunkOrigin)` during the build. It costs one matrix
push and translate per mesh draw. Check the impact with the F3 frame time before keeping
it.

## Verify

Teleport to about ±12.7M, ±1M and ±100k on X and Z, then compare seams, snow-layer
heights and camera jitter against a build from before the change.
