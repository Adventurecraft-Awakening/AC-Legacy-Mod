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

## Possible: frustum culling in float or int32

Today `ExCameraView` takes `long` world corners, `MixinCamera` subtracts the `double` camera
position, and `MixinFrustum` tests the float planes in double. With a render origin near the
camera, corners could be `int`s relative to that origin, with the camera's offset from it
computed once per frame as a `float`. The tests could then run in float, or in int32 16.16 fixed
point (3 terms of 2^16 × 2^12 fit in an int, so ±4096 blocks).

- **Measured on the M4 Pro only (2026-12-20), no gain.** `scripts/FrustumBench.java`, ns per
  64-block box over 6 random plane sets, two runs: double (current code) 5.0–9.5, float
  5.2–8.8, int32 with each plane's corners picked once per frame 6.4–10.3. Picking the corners
  once per frame was slower in double too. Float and double classified all 8192 boxes the same.
  Scalar float and double cost the same there; the time goes to the early-exit branches.
- **Not measured elsewhere.** On other CPUs (x86 desktops, low-end ARM) float might win: some
  cores have slower FP64, and float packs twice the lanes if the JIT or the Vector API
  vectorizes the loop. That's a guess.
- **Precision is no obstacle.** A float step at 2048 blocks is about 1e-4 blocks.
- **Vanilla's own float planes are the weak part.** `scripts/FrustumPrecision.java <far>`
  replicates `Frustum.calculateFrustum` in float against exact double planes over 200k random
  views: the far plane comes from the difference of two nearly equal floats and is off by up to
  0.12 blocks at a far distance of 415 and by several blocks (4.7 at 1607) at large ones, while
  the side and near planes stay within 0.0003 blocks. `MixinFrustum`'s double tests don't have
  this error. The script's model of the driver-side rotation math is a guess.
- **To act on it:** run `java scripts/FrustumBench.java` on an x86 machine and a low-end ARM
  one. Switch to float only if it wins 10% or more there and the frustum calls show up in a
  profile (`scripts/JfrProfile.java` self time of `classifyBox`, `cubeInFrustum` and
  `isBoxInFrustumFully`).

## Verify

Teleport to about ±12.7M, ±1M and ±100k on X and Z, then compare seams, snow-layer
heights and camera jitter against a build from before the change.
