# Circular fog, like modern Minecraft

Make fog depend on how far terrain is from the camera, not on where the camera looks, so the
visible world ends in a circle at the render distance. Do this with the move to our own
shaders (the same move as [floating-world-origin.md](floating-world-origin.md)).

## Today (verified in code)

- `MixinGameRenderer.setupFog` uses fixed-function GL fog. Over land it's `GL_LINEAR`, from
  `world.getFogStart(renderDistance × ofFogStart)` to `world.getFogEnd(renderDistance)`;
  maps can override both. Water, lava and thick fog use `GL_EXP` with a density.
- The distance GL fogs by depends on the driver and the option:
  - **Fancy fog** sets `GL_EYE_RADIAL_NV`, radial distance, but only when the driver has
    `GL_NV_fog_distance`. Guess, to check with `glGetString(GL_EXTENSIONS)`: macOS doesn't
    expose it, so fancy fog there is the same as fast.
  - **Fast fog** sets `GL_EYE_PLANE_ABSOLUTE_NV`, or without the extension gets the driver's
    default, which is usually eye-plane depth. Eye-plane fog changes with the view
    direction: turning the camera fogs and unfogs terrain at the sides.
- The render grid is a square (`MixinWorldEventRenderer.allChanged`), so its corners reach
  √2 × further than its sides, and the fog doesn't match either.
- The fog cull (`LevelRenderer.cull`, 2026-12-19) hides sections deeper than 1.2 × the fog end,
  by near-plane depth. It can't be exact while the fog distance itself is uncertain.
- The sky's dark disc is drawn only below the horizon (y 63) since 2026-12-19, so above it
  terrain fades into the fog-coloured clear colour, as in modern Minecraft.

## How modern Minecraft does it

- Fog is computed in the shaders from the camera-relative vertex position. Terrain uses a
  **cylindrical** shape, `max(length(pos.xz), abs(pos.y))`; entities and other things use a
  spherical one, `length(pos)`.
- Over land the fog ends at the render distance in blocks (`renderDistance × 16`) and starts
  `clamp(end / 10, 4, 64)` blocks before it, so the fade is short and the same in every
  direction.
- Sections are loaded and drawn within a circle (cylinder) of the render distance, and culled
  by the same distance, so nothing outside the fog is drawn at all.
- The sky blends to the fog colour toward the horizon, and the dark disc is drawn only below
  the horizon height.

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
   fog end with no margin.
4. **Circular render and load distance.** Allocate render sections, and load world chunks,
   only within the circle. It's about 21% less than the square (π/4 of it). Ties in with the
   region plan and the chunk cache's load distance
   ([chunk-cache-unloading.md](../world/chunk-cache-unloading.md)).
5. **Water, lava and thick fog.** Move them to linear fog in the shader with short ranges, as
   modern Minecraft does, so the fog cull covers them too.

A fixed-function stopgap isn't worth it: `GL_EXT_fog_coord` takes a fog coordinate per
vertex, but chunk meshes are built once, and the distance changes every frame.

## Check

Turning the camera on the spot doesn't change which terrain is fogged. The visible world ends
in a circle; the grid's corners are never drawn. The `C:` line's drawn count doesn't depend on
yaw. Water, lava and maps with custom fog still look right.
