# Keep the vertices of text between frames

Text is laid out, cut and turned into quads again in each frame, even if nothing changed. Keep the finished quads
instead, and only draw them. Idea of the User, who recalls that modern vanilla does this (2027-01-02); check in a mapped jar.

**Status:** not scheduled, nothing built. It isn't needed for speed so far, see below.

## Now

- [TextRendererState](../../src/main/java/dev/adventurecraft/awakening/common/TextRendererState.java) writes each char as
  a quad to a `Tesselator`, two with a shadow. Lines under text are a second run, without a texture (#223).
- `ListWidget` also builds layouts in each frame: one per visible cell besides the name, one per text that is cut, and the
  labels of the header. The names, and the matches of a search in them, are kept.
- **Cost of these layouts** (M4 Pro, tight loop outside the game, 2027-01-02): 70 ns and 888 bytes per cell, 280 ns and
  2,088 bytes per cut text. For 30 rows with 4 such cells each and all names cut, that is about 17 µs and 170 kB per frame.
- Not measured: what the quads and their upload cost, and garbage collection in the game.

## What is in the way

- The shared `Tesselator` uploads and draws in `end()`, and also by itself when its array is full. It can't hand out its vertices.
- [MemoryTesselator](../../src/main/java/dev/adventurecraft/awakening/client/rendering/MemoryTesselator.java) keeps them, and
  [ChunkMesh](../../src/main/java/dev/adventurecraft/awakening/client/renderer/ChunkMesh.java) draws them from a buffer. Both are made for
  terrain: blocks of memory from a `BlockAllocator`, and one buffer per mesh.
- `TextRendererState.begin` binds the texture, and `end` draws the lines with `DrawUtil`. Collecting quads must do neither.
- Colors are in the vertices, so the fading of chat changes all of them. A shader could fade a finished mesh, see
  [gpu-api.md](../graphics/gpu-api.md).

## Design (a guess, to be measured)

- **What to keep:** the quads of one text at the origin, for a layout, width, color and shadow. Position and scrolling
  come from the matrix, or from an offset while copying.
- **How to draw them:** a buffer for each text means a draw for each text, while a row of a list is one draw now. Copying kept
  vertices into a shared batch keeps the number of draws, and skips the layout, the cutting and the lookup of chars.
- **When to drop them:** if the layout, the width of the column or the color changes. The font only changes with a restart.

**First step:** profile a full list and a full chat, to see whether text is worth it at all.

## Smaller steps, without the Tesselator

Each its own change. They remove the layouts per frame from `ListWidget`, but not the quads.

1. **Keep layouts in the cells:** `ListColumn.Cell` holds a `TextLayout` instead of a `String`. `FileItem` already keeps its cells.
   That is about 60% of the 170 kB. The labels of the header can be built in `refresh()`, as the count changes only there.
2. **Draw cut texts without a layout:** replace `TextRendererState.cut` with a method that draws the part that fits and then
   the "...", and returns the width. It needs the width first, to align to the right.
3. **Reuse one formatter for a search:** `matchItem` makes a `LayoutFormatter` for each item, even for those that don't match.
   `LayoutFormatter` would need a `clear()`; `build()` already copies, so finished layouts are safe.
