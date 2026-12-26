# Terrain jitter and gaps far from the origin

Make rendering camera-relative so precision no longer depends on world position. Do this when the
renderer moves to modern OpenGL with our own shaders.

**Status:** nothing done. Chunk meshes still store absolute positions.

## Symptom and cause

- At X ≈ -12,712,872 (2026-12-16 screenshot): a grid of seams between blocks, and thin geometry
  (snow layers, slabs) snaps to whole-block heights or edges. The view probably jitters as the
  camera moves. It isn't a performance problem.
- Chunk meshes hold **world-absolute** `GL_FLOAT` positions
  ([MixinClass_66](../../src/main/java/dev/adventurecraft/awakening/mixin/MixinClass_66.java)
  `ac$generateMesh`, [ChunkMesh](../../src/main/java/dev/adventurecraft/awakening/client/renderer/ChunkMesh.java)
  `draw`), and
  [MixinWorldEventRenderer](../../src/main/java/dev/adventurecraft/awakening/mixin/client/render/MixinWorldEventRenderer.java)
  `renderChunks` draws them all under one translate by the negated camera position, which the
  driver holds in float.
- From 8,388,608 to 16,777,216 (2^23 to 2^24) a float holds only whole numbers, leaving errors of
  about one block. It degrades gradually before that: ulp is 1/16 at 1M and 1/128 at 65k, so some
  shimmer may show much closer.

## Fix with shaders

1. Build chunk vertices **relative to the chunk origin** (0..16 plus padding). They then fit small
   types, for example `u16`/`snorm16`, which also shrinks VBOs.
2. Per chunk, upload `chunkOrigin - cameraPos` as a uniform, computed in **double on the CPU**,
   then cast to float. Vertex shader: `view_rotation * (local + chunkOffset)`.
3. Pass the camera rotation separately from its translation, so the view matrix never holds large
   values.
4. Do the same for everything else drawn in world space: entities, tile entities, particles, the
   selection box, `AC_MapEditing` previews, sky, clouds and weather. Many already subtract the
   camera position in double on the CPU; check each one.

**Interim fix without shaders, if needed sooner** (as vanilla b1.7.3 did): `MemoryTesselator`
`offset(-chunkOrigin)` during the build, then per mesh `glPushMatrix` →
`glTranslated(chunkOrigin - camera)` → draw → `glPopMatrix`. Check the F3 frame time before
keeping it.

## Possible: frustum culling in float or int32

Today [MixinCamera](../../src/main/java/dev/adventurecraft/awakening/mixin/client/util/MixinCamera.java)
subtracts the `double` camera position and
[MixinFrustum](../../src/main/java/dev/adventurecraft/awakening/mixin/client/util/MixinFrustum.java)
tests the float planes in double. With a render origin near the camera, box corners could be `int`s
relative to it, with the camera's offset computed once per frame as a `float`. Tests could then run
in float, or int32 16.16 fixed point (3 terms of 2^16 × 2^12 fit in an int, so ±4096 blocks).

- **No gain on the M4 Pro (2026-12-20).** [FrustumBench](../../scripts/FrustumBench.java), ns per
  64-block box, 6 random plane sets, two runs: double (current) 5.0–9.5, float 5.2–8.8, int32 with
  each plane's corners picked once per frame 6.4–10.3. Picking corners once per frame was slower in
  double too. Float and double classified all 8192 boxes the same. Time goes to the early-exit
  branches.
- **Not measured elsewhere.** Guess: float might win on cores with slower FP64, or if the loop gets
  vectorized (twice the lanes).
- **Precision is no obstacle:** a float step at 2048 blocks is about 1e-4 blocks.
- **The float planes are the weak part.** [FrustumPrecision](../../scripts/FrustumPrecision.java)
  `<far>` compares vanilla's `Frustum.calculateFrustum` in float against exact double planes over
  200k random views. The far plane, a difference of two nearly equal floats, is off by up to 0.12
  blocks at a far distance of 415 and by several blocks (4.7 at 1607) at large ones; side and near
  planes stay within 0.0003 blocks. `MixinFrustum` tests against these planes, so its far test
  carries the error. The script's model of the driver's rotation math is a guess. Possible
  fix, not decided (~15 lines): at the end of `Frustum.calculateFrustum`, set the far plane to the
  negated near plane with offset `(f − n) − near[3]`, where `f = P[14] / (P[10] + 1)` and
  `n = P[14] / (P[10] − 1)`, in double from the float projection matrix. It matters only without
  fog, or with a map fog end beyond ~far/1.2.
- **To act on it:** run `java scripts/FrustumBench.java` on an x86 machine and a low-end ARM one.
  Switch to float only if it wins 10% or more there and the frustum calls show in a profile
  ([JfrProfile](../../scripts/JfrProfile.java) self time of `classifyBox`, `cubeInFrustum`,
  `isBoxInFrustumFully`).

## Verify

Teleport to about ±12.7M, ±1M and ±100k on X and Z, then compare seams, snow-layer heights and
camera jitter against a build from before the change.
