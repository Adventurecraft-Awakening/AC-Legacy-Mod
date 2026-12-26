# Circular fog, like modern Minecraft

Fog terrain by its distance from the camera, not by view direction, so the visible world ends in a
circle at the render distance. Terrain must also fade into the sky behind it, on land and
underwater, so its edge leaves no outline. Do this with the move to our own shaders (the same move
as [floating-world-origin.md](floating-world-origin.md)).

**Status:** the fog, its cull and the sky are still fixed-function. Render sections are already
allocated in a rough circle (part of step 4). Steps 1-3, 5, 6 and the rest of 4 are left.

## Today

- [MixinGameRenderer](../../src/main/java/dev/adventurecraft/awakening/mixin/client/render/MixinGameRenderer.java)
  `setupFog`: `GL_LINEAR` over land (maps can override start and end), `GL_EXP` for water, lava and
  thick fog.
- Fancy fog is radial (`GL_EYE_RADIAL_NV`), fast fog is eye-plane, so turning the camera changes
  what fast fog covers. Both need `GL_NV_fog_distance`; without it the driver picks, usually
  eye-plane. macOS lists the extension on an M4 Pro (`2.1 Metal`, 2026-12-19); whether
  GL-on-Metal honours radial fog hasn't been checked by eye.
- [MixinWorldEventRenderer](../../src/main/java/dev/adventurecraft/awakening/mixin/client/render/MixinWorldEventRenderer.java)
  `cull` hides what is deeper than 1.2 × the linear fog end, by near-plane depth
  (details in [region-level-caches.md](../world/region-level-caches.md)). `configurableSky2` draws
  the dark disc only below y 63.
- **Outline above the horizon:** terrain fades to one flat colour, but the sky behind it has a
  gradient, sun, moon and stars. A culled, fully fogged hill leaves a hole that shows the sky.
- **Underwater** water fog (density 0.1) leaves about 20% of the sky plane visible straight up,
  and sunrise glow, sun, moon and stars are drawn with fog off.
- **Exponential fog isn't culled.** A cutoff at `ln(255) / density` (55 blocks in water, 277 in
  clear water, 2.8 in lava, each × 1.2) is shelved on `archive/exp-fog-cutoff` (2026-12-26;
  compiles, not run in game): it would bring the holes above much closer to the camera.

## How modern Minecraft does it

From the 26.4.1 client's shaders and decompiled classes (2026-12-26).

**Terrain fog** (`fog.glsl`, `FogRenderer`): in the shaders, from the camera-relative position, the
larger of two linear fogs.

- **Render distance:** cylindrical, `max(length(pos.xz), abs(pos.y))`. Ends at
  `renderDistance × 16`, starts `clamp(end / 10, 4, 64)` blocks before that.
- **Environmental** (air, water, lava, powder snow, blindness): spherical, `length(pos)`. Water
  runs from -8 to 96 blocks by default, the end scaled by how far the eyes have adjusted. Lava
  runs from 0.25 to 1.
- No culling by the shorter environmental fog was found in `LevelRenderer` or
  `SectionOcclusionGraph`.

**Sky** (`SkyRenderer`, `sky.fsh`, `sky_occluder.fsh`)

- The sky disc has its own fog from 0 to a sky end: the smaller of the render distance and 512
  blocks in air, the environmental fog's end in water.
- **Sky occluder:** a full-screen pass after sun, moon and stars that covers them with the fog
  colour by the view ray's angle above the horizon. It replaces the dark disc.

  | Camera | Starts to cover at | Fully covered from |
  |---|---|---|
  | In air | -1° | -8° and below |
  | Underwater | 40° | 20° and below |
  | Below the world | 15° | 10° and below |

- In lava, powder snow and blindness the sky isn't drawn; the background is the fog colour.

**Blending the two** (`terrain.fsh`, "Improved Fog" option, on by default)

- The sky is drawn into its own texture first. Terrain fades into that texture's pixel behind it,
  so there is no outline at the fog end. The texture is copied to uncovered pixels after solid
  terrain.
- Render distance fog fades straight to the sky. Environmental fog fades to the fog colour and
  moves over to the sky only in its last 10%.
- Only terrain does this; entities fade to the flat fog colour.
- With the option off, only the occluder hides the seam, so hills above the horizon keep their
  outline.

## Plan

1. **Terrain shader with fog.** Camera-relative positions come with
   [floating-world-origin.md](floating-world-origin.md). Compute the cylindrical fog distance in
   the vertex shader and blend in the fragment shader. Anything not yet on shaders keeps
   `GL_LINEAR` with the same start and end, so the two match.
2. **Fog range from the render distance.** End at the render radius in blocks, start
   `clamp(end / 10, 4, 64)` before it, unless a map overrides via `world.getFogStart` /
   `getFogEnd`. Check that AC maps with custom fog still look as their authors meant.
3. **Exact fog cull.** Replace the near-plane test and its 1.2 factor with the cylindrical distance
   to the nearest point of a section, box or region, with no margin. Needs step 6 first, or the
   exact cull shows a hard edge.
4. **Circular render and load distance.**
   - *Done for render sections, per 64-block box column:*
     [RenderSectionTree](../../src/main/java/dev/adventurecraft/awakening/client/renderer/RenderSectionTree.java)
     `update` (see [render-section-tree.md](../world/render-section-tree.md)).
   - Left: load world chunks only within the circle. A circle is about 21% less than the square
     (π/4 of it). Ties in with [region-level-caches.md](../world/region-level-caches.md).
5. **Water, lava and thick fog.** Short linear fog in the shader, as modern Minecraft does, so the
   fog cull covers them. Until then they stay unculled.
6. **Fade terrain into the sky.** In this order, checking after each whether the rest is needed:
   1. **Sky occluder** instead of the dark disc, with the angles above; skip the sky in lava. Hides
      sun, moon and stars near the horizon underwater; no extra render target.
   2. **Sky fog end.** Fog the sky disc from 0 to the sky end in its shader, using the water fog's
      end underwater. Replaces stretching the sky plane (`configurableSky1`).
   3. **Sky texture** at window resolution that the terrain shader fades into. Only this removes
      the outline of hills above the horizon. Costs one full-size colour target, one copy to the
      screen and one texture read per fogged pixel.

Ruled out: a fixed-function stopgap with `GL_EXT_fog_coord`. It takes a fog coordinate per vertex,
but chunk meshes are built once and the distance changes every frame.

## Check

- Turning on the spot doesn't change which terrain is fogged, and the `C:` line's drawn count
  doesn't depend on yaw. The visible world ends in a circle.
- Water, lava and maps with custom fog still look right.
- No outline where terrain ends, at a hill past the fog end: at noon, at sunset toward the sun, at
  night with stars behind it, underwater toward a low sun, and slightly downward over a deep ocean
  floor with clear water on.
- Turning the fog cull off changes no pixels, apart from entities.

## Open questions

- **Entities** could sample the sky too, once terrain does (modern Minecraft doesn't).
- **Clouds** are drawn after terrain here, so terrain fading into the sky texture won't match a
  cloud behind it. Modern Minecraft blends clouds in only with "Improved Transparency" on.
- **Clear water** has no modern counterpart and needs its own fog end; 277 blocks matches today's
  density.
