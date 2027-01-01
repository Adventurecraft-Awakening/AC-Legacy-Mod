# Texture bleeding from mipmaps and multisampling

Pixels of a neighbor in the same texture show at the edges of tiles and of model faces. The User saw it with mipmaps and with
MSAA, and worst with both (2027-01-01). On tiles, a wrong filter was most of it, and is fixed. MSAA and anisotropic
filtering (AF) are left.

**Status:** not scheduled, and waits for our own shaders: step 1 of [gpu-api.md](gpu-api.md). The User expects to do it after
the graphics API is updated. Done so far: the trim of script models, the filter
of linear mipmaps and the height of 3D grass, see below.

**Recommendation:** texture arrays for tiles. For models, clamp the texture coordinates in the shader, and leave space
around the faces in the texture.

## Causes

- **Rounding.** The coordinates of a face end exactly between two pixels. Without mipmaps and MSAA this shows only when an
  edge lies exactly on the center of a pixel of the screen, such as a face drawn flat. Any trim fixes it.
- **MSAA samples outside the face.** A pixel that is only partly covered still reads the texture at its center, which can
  be outside. The further away, the more of the texture that is. Mipmaps aren't needed for it.
- **Mipmaps mix the neighbors in, on models.** A pixel of the first level is the average of 2x2, so the neighbor is in it
  wherever the sample lies, unless the face starts and ends at even pixels. Each further level doubles that. With MSAA too, a
  small step outside lands on a pixel that covers more of the neighbor.
  - **Not on tiles of 16 pixels:** they start at multiples of 16, so up to level 4, the highest in the options, no pixel has
    two tiles in it.
- **AF reads several samples** in a long area, which reaches into the next tile at a flat angle.

## Measured

On an M4 Pro with OpenGL 2.1, 2027-01-01. Other GPUs may round differently.

**Models:** single faces of random cubes, white with red around them in the texture. The share of their pixels with any red, by
trim:

| MSAA | Mipmaps | View | Screen pixels per texture pixel | No trim | 1/64 pixel | 0.1 pixel |
|---|---|---|---|---|---|---|
| Off | Off | Random angles | 8, 2 and 0.5 | 0% | 0% | 0% |
| Off | Off | Straight on, moved by half pixels | 8 | 2.1% | 0% | 0% |
| 4x | Off | Random angles | 8 | 5.6% | 4.3% | 0.9% |
| 4x | Off | Random angles | 2 | 20% | 19% | 12% |
| 4x | Off | Random angles | 0.5 | 51% | 51% | 47% |
| Off | Nearest | Random angles | 0.5 | 59% | 58% | 57% |
| Off | Linear | Random angles | 0.5 | 83% | 82% | 75% |
| 4x | Nearest | Random angles | 0.5 | 79% | 79% | 77% |
| 4x | Linear | Random angles | 0.5 | 91% | 90% | 87% |

- At 0.5 the faces are a few pixels in size, so nearly all of their pixels are at an edge.
- The code is on the local tag `local/texture-bleeding`, as `TrimCheck`. Run it again once something here changes.

**Tiles,** in the game: a strip of one tile, white with all other tiles red. The share of red in the color of its most distant 25
rows of pixels, with mipmaps at 4. "Old" is before the fix of the filter:

| MSAA | AF | Mipmaps off | Nearest | Linear, old | Linear |
|---|---|---|---|---|---|
| Off | 1x | 0% | 0% | 27.7% | 0% |
| Off | 16x | | | 16.7% | 16.4% |
| 4x | 1x | 19.3% | 19.3% | 33.7% | 19.3% |
| 4x | 16x | | | 24.2% | 24.1% |

- So mipmaps and MSAA only added up because of the filter. Mipmaps add nothing to MSAA now.
- The code is on the local tag `local/bone-light-and-mip-filter`, as `GameLook`.

## Done

- **The trim of script models is a tenth of a pixel,** in
  [ExTexturedQuad](../../src/main/java/dev/adventurecraft/awakening/extension/client/model/ExTexturedQuad.java). Vanilla has the
  same at 64x32, but as a fixed part of the texture, so at a width of 512 it was 0.8 pixels and cut off the edges of faces.
  - Kept although it does nothing at random angles with the default settings: it is free, and close up it prevents most
    of the bleeding of MSAA. The 1/64 pixel of Blockbench doesn't.
  - Compared on the models of 84 scripts of the Zelda map: none looks broken, and some get edges back that were cut off,
    such as the shield of Armos.
  - **The cost:** the old trim hid a little of the bleeding of mipmaps on large textures. With "Linear", distant models got
    slightly darker edges, most visible on the turtle boss. That was before the fix of the filter, and not compared since.
- **"Linear" mipmaps no longer blur within a level.**
  [GLFilter](../../src/main/java/dev/adventurecraft/awakening/client/gl/GLFilter.java) chose the filter by the type of mipmaps
  only, so nearest textures were read across the edges of tiles. In the game, a grid of neighbor colors on distant ground and black
  lines over the grass are gone, as long as AF and MSAA are off.
  - Distant terrain shimmers 7% more when the camera moves, still less than with "Nearest" or without mipmaps.
  - AF works as before with the nearest filter: fine stripes stay as sharp (M4 Pro; other drivers may need a linear one).
- **3D grass is only as high as its blades.** With MSAA or AF, the tile above it in the atlas showed one block over the ground.
  Now empty rows are next to the edge. In pictures of the same place with AF 16x, MSAA 4x and both, the dots and lines are gone.
  The code of that check wasn't kept.
  - `updateGrassTop` in `MixinTextureManager` counts the empty rows whenever `/terrain.png` loads, as maps can have taller
    grass. The User finds that a little hacky, but fine until there are custom models.
  - Once an animation draws on those tiles, the faces are a full block high again, as each frame could have another height. That
    stays when it is removed, since its last frame does too, until the texture loads again.
  - Then, and with grass that fills its tiles to the top, the edge bleeds as before.
  - Other plants still bleed if their tile is filled to the top. With MSAA, tall grass has a faint line above it.

## Tiles: texture arrays

Each tile gets a layer with its own mipmaps, so there is no neighbor for MSAA or AF to read. Centroid sampling isn't needed for
them.

- **Wrapping decides what a sample outside reads.** Full blocks should repeat. Plants and other tiles with transparent edges
  should clamp, or a line of their bottom can show at the top.
- **All layers have the same size.** Maps with tiles of several sizes need them scaled, or an array for each size. Not
  looked at: what the maps in use have.
- **It doesn't need the new API.** SDL_GPU, Vulkan and WebGPU all have arrays, but so does the 2.1 context on macOS
  (`GL_EXT_texture_array` is in its list of extensions). Fixed function can't sample them, so they need shaders.
- Not looked at: everything that replaces or animates parts of the atlas today, such as `AC_TextureBinder`, and
  who else reads `terrain.png` by tile coordinates.

## Models: clamp in the shader

All faces of a model share a texture, so arrays don't help.

- **Clamp the coordinates to the area of the face,** half a pixel inside. This fixes MSAA without centroid sampling. Each
  vertex needs the area of its face.
- **Centroid sampling** also fixes MSAA, and GLSL 1.20 has it as `centroid varying`. But it moves the samples unevenly at edges,
  and the GPU chooses the level of mipmaps by the distance between samples, so edges can get the wrong level (from
  memory, not tried). Clamping could also serve tiles until they have arrays.
- **Neither fixes mipmaps.** For those, the textures need space around each face, filled with its edge pixels. Textures
  come from the maps, so the game would have to add it while loading, or models could go without mipmaps.

## Ruled out

- **A larger trim:** at the first level of mipmaps it would have to be a whole pixel, which cuts off what the map's
  author drew.
- **Doing it with fixed function:** it has neither centroid sampling, clamping to an area nor arrays.
