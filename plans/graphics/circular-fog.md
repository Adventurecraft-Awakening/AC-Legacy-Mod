# Circular fog, like modern Minecraft

Make fog depend on how far terrain is from the camera, not on where the camera looks, so the
visible world ends in a circle at the render distance. Terrain also has to fade into the sky
behind it, on land and underwater, so its edge leaves no outline. Do this with the move to our
own shaders (the same move as [floating-world-origin.md](floating-world-origin.md)).

## Today (verified in code)

- `MixinGameRenderer.setupFog` uses fixed-function GL fog. Over land it's `GL_LINEAR`, from
  `world.getFogStart(renderDistance × ofFogStart)` to `world.getFogEnd(renderDistance)`;
  maps can override both. Water, lava and thick fog use `GL_EXP` with a density.
- The distance GL fogs by depends on the driver and the option:
  - **Fancy fog** sets `GL_EYE_RADIAL_NV`, radial distance, but only when the driver has
    `GL_NV_fog_distance`. macOS exposes it: the extension list that `Config.logOpenGlCaps`
    logs on an M4 Pro (`2.1 Metal`) includes it (2026-12-19). Whether Apple's GL-on-Metal
    honours radial fog hasn't been checked by eye.
  - **Fast fog** sets `GL_EYE_PLANE_ABSOLUTE_NV`, or without the extension gets the driver's
    default, which is usually eye-plane depth. Eye-plane fog changes with the view
    direction: turning the camera fogs and unfogs terrain at the sides.
- The render grid is a square (`MixinWorldEventRenderer.allChanged`), so its corners reach
  √2 × further than its sides, and the fog doesn't match either.
- The fog cull (`LevelRenderer.cull`, 2026-12-19) hides sections deeper than 1.2 × the fog end,
  by near-plane depth. It can't be exact while the fog distance itself is uncertain.
- The sky's dark disc is drawn only below the horizon (y 63) since 2026-12-19, so above it
  terrain fades into the fog-coloured clear colour, as in modern Minecraft.
- **Terrain above the horizon still leaves an outline.** It fades to one flat fog colour, but
  the sky behind it is a gradient with a sun, moon and stars. A fully fogged hill is a
  fog-coloured silhouette, and culling it leaves a hole that shows the sky.
- **Underwater the sky is hardly hidden.** The sky plane is 16 blocks above the camera, so
  water fog (density 0.1) leaves about 20% of it visible straight up. `renderSky` draws the
  sunrise glow, sun, moon and stars with fog off, so they show at full strength.
- **Exponential fog isn't culled**, because it has no end. A cutoff where 1/255 of the terrain
  still shows, `ln(255) / density`, was tried on 2026-12-26: 55 blocks in water, 277 in clear
  water, 2.8 in lava, each × 1.2 in the cull. It compiles but wasn't run in game. It's a few
  lines in `setupFog`, but it would put the holes above much closer to the camera.

## How modern Minecraft does it

Read from the 26.4.1 client's shaders and decompiled classes (2026-12-26).

**Terrain fog** (`fog.glsl`, `FogRenderer`)
- Computed in the shaders from the camera-relative vertex position, as the larger of two
  linear fogs:
  - **Render distance fog** uses a cylindrical distance, `max(length(pos.xz), abs(pos.y))`. It
    ends at `renderDistance × 16` and starts `clamp(end / 10, 4, 64)` blocks before that, so
    the fade is short and the same in every direction.
  - **Environmental fog** (air, water, lava, powder snow, blindness) uses a spherical distance,
    `length(pos)`. Water runs from -8 to 96 blocks by default, with the end scaled by how far
    the player's eyes have adjusted. Lava runs from 0.25 to 1.
- Sections are drawn only within the view distance. I found no culling by the shorter
  environmental fog in `LevelRenderer` or `SectionOcclusionGraph`.

**Sky** (`SkyRenderer`, `sky.fsh`, `sky_occluder.fsh`)
- The sky disc has its own fog, from 0 to a sky end: the smaller of the render distance and 512
  blocks in air, and the environmental fog's end in water.
- **Sky occluder:** a full-screen pass after the sun, moon and stars that covers them with the
  fog colour, by the angle of the view ray above the horizon. It replaces the dark disc.

  | Camera | Starts to cover at | Fully covered from |
  |---|---|---|
  | In air | -1° | -8° and below |
  | Underwater | 40° | 20° and below |
  | Below the world | 15° | 10° and below |

- In lava, powder snow and blindness the sky isn't drawn; the background is the fog colour.

**Blending the two** (`terrain.fsh`, the "Improved Fog" option, on by default)
- The sky is drawn into its own texture first. Terrain samples it at its own pixel and fades
  into that colour instead of the flat fog colour. At the fog end a terrain pixel equals the
  sky behind it, so there is no outline.
- Render distance fog fades straight to the sky. Environmental fog fades to the fog colour, and
  moves over to the sky only in its last 10%.
- After the solid terrain, the sky texture is copied to the pixels nothing covered.
- Only terrain does this. Entities still fade to the flat fog colour.
- With the option off, terrain fades to the flat colour and only the occluder hides the seam,
  so hills above the horizon keep their outline.

## Plan

1. **Terrain shader with fog.** Camera-relative positions come with the floating-origin
   work; compute the cylindrical fog distance in the vertex shader and blend in the fragment
   shader. Keep `GL_LINEAR` fixed-function fog for anything not yet on shaders, with the same
   start and end, so the two match while both exist.
2. **Fog range from the render distance.** End at the render radius in blocks, start
   `clamp(end / 10, 4, 64)` before it, unless a map overrides them through
   `world.getFogStart` / `world.getFogEnd`. Check that AC maps with custom fog still look as
   their authors meant.
3. **Exact fog cull.** Replace the near-plane test and its 1.2 factor with the same
   cylindrical distance from the camera to the nearest point of a section (or a box or
   region, see [region-level-caches.md](../world/region-level-caches.md)), culling beyond the
   fog end with no margin. This needs step 6 first: until terrain at the fog end matches the sky
   behind it, an exact cull shows a hard edge.
4. **Circular render and load distance.** Allocate render sections, and load world chunks,
   only within the circle. It's about 21% less than the square (π/4 of it). Ties in with the
   region plan and the chunk cache's load distance
   ([chunk-cache-unloading.md](../world/chunk-cache-unloading.md)).
5. **Water, lava and thick fog.** Move them to linear fog in the shader with short ranges, as
   modern Minecraft does, so the fog cull covers them too. Until then they stay unculled.
6. **Fade terrain into the sky.** In this order, checking after each whether the rest is needed:
   1. **Sky occluder.** Replace the dark disc with a pass that covers the sky by view angle, with
      the angles above. Skip the sky in lava. This hides the sun, moon and stars near the horizon
      underwater, and needs no extra render target.
   2. **Sky fog end.** Fog the sky disc from 0 to the sky end in its shader, using the water
      fog's end while underwater. This replaces stretching the sky plane (`configurableSky1`).
   3. **Sky texture.** Draw the sky into a texture at the window's resolution and let the terrain
      shader fade into it. Only this removes the outline of hills above the horizon. It costs one
      full-size colour target, one copy to the screen, and one texture read per fogged pixel.

A fixed-function stopgap isn't worth it: `GL_EXT_fog_coord` takes a fog coordinate per
vertex, but chunk meshes are built once, and the distance changes every frame.

## Check

Turning the camera on the spot doesn't change which terrain is fogged. The visible world ends
in a circle; the grid's corners are never drawn. The `C:` line's drawn count doesn't depend on
yaw. Water, lava and maps with custom fog still look right.

For the sky, look for an outline where terrain ends:
- **On land:** at a hill that rises past the fog end, at noon, at sunset toward the sun, and at
  night with stars behind it.
- **Underwater:** at a hill beyond the fog end toward a low sun, and slightly downward over a deep
  ocean floor with clear water on.
- **Fog cull:** turning it off changes no pixels, apart from entities.

## Open questions

- **Entities** at the fog end keep a flat fog colour in modern Minecraft. Sampling the sky for
  them too would be a small addition once terrain does it.
- **Clouds** are drawn after terrain here, so terrain that fades into the sky texture won't match
  a cloud behind it. Modern Minecraft blends clouds in only with "Improved Transparency" on.
- **Clear water** has no modern counterpart. It needs its own fog end; 277 blocks matches
  today's density.
