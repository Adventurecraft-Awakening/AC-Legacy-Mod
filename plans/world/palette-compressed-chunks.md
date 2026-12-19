# Palette-compressed chunks

Store each chunk section as a small palette of the blocks it holds plus packed indices into it,
the way modern vanilla does. The in-memory part can be done any time, since saves keep their
format. Changing the saved format is a later, separate step.

## Today

- `LevelChunk` holds `blocks` as a flat `byte[32768]` indexed `x << 11 | z << 7 | y`, plus three
  `DataLayer` nibble arrays (data, sky light, block light) of 16 KiB each: about 80 KiB per chunk,
  whatever it holds. `ChunkCacheStats` counts these sizes for the `W:` line.
- Direct readers of `blocks`: `MixinChunk` (12 uses, `setTileAndData`, light),
  `ChunkLight.columnSky` and `ChunkLight.spread` (take the array), `MixinWorld` (one read),
  `AC_Blocks.convertACVersion` on load (`MixinWorldManager`), and terrain generation, which fills
  an array and hands it to `new LevelChunk(level, blocks, x, z)`.
- Mesh building already reads through `getTileColumn` and `getDataColumn` (`LevelRegion.read`),
  so it doesn't depend on the layout.
- Chunk lighting builds a 256-entry emission table per chunk (`ac$emissionTable`), so that it
  calls `getBlockLightValue` only for blocks whose light depends on their position.

## Why

- **Memory.** Most sections hold a few block types and many hold one (air, stone). A one-entry
  section needs no indices at all. Chunks the cache keeps loaded were a large part of the heap
  growth seen while flying (see [chunk-cache-unloading.md](chunk-cache-unloading.md); the
  unload sweep has since fixed the growth itself).
- **Copying world data for meshes.** `LevelRegion.read`, which copies a section's blocks,
  data and light into the mesh builder on the main thread, was 32% of main-thread samples in
  the 2026-12-19 JFR flight (new world, render distance 64). With palettes, a single-entry
  section copies as one value, and others copy indices plus a small palette.
- **Per-palette tables.** Anything looked up per block id becomes a lookup per palette entry:
  - Emission: a section where no entry emits light and none has positional light has nothing to
    seed, so the seeding loop skips it instead of getting cheaper.
  - Opacity (`Tile.lightBlock`): an all-air section is fully transparent, so column sky light
    can fill straight through it; a section of only opaque blocks stops light at its border.
  - The same applies to other per-id properties (`neighborLit`, render shape, tickability).

## Plan, in memory (saves unchanged)

1. **Measure first.** Count, over loaded chunks, how many 16×16×16 sections have 1, 2, 3–4,
   5–16 and more distinct block ids, and the bytes a palette layout would take. A debug line or
   a one-off scan run from a command is enough. This says which index widths matter.
2. **A section type** holding the palette and indices packed at 0, 1, 2, 4 or 8 bits, growing
   the width when a new id doesn't fit. Decide whether metadata goes into the palette entry
   (id and data as one state, like modern vanilla) or stays a separate nibble array; the
   measurement in step 1 should count both ways.
3. **Accessors first, then the switch.** Route every direct reader of `blocks` through
   `getTile` and the column accessors, keeping the flat array behind them, and check that
   nothing changed. Then swap the storage behind the accessors.
4. **Light over sections.** Give `ChunkLight` section-aware entry points: per-palette emission
   and opacity, skipping sections with nothing to seed and filling sky light through all-air
   sections. Check that light matches the flat version on the same chunks.
5. **Generation and loading** build sections directly: terrain generation and `load` convert the
   flat array once, `AC_Blocks.convertACVersion` runs over palette entries instead of blocks.
6. **Saving** writes the flat `Blocks` and `Data` arrays as today, expanded from the sections.

## Later: saved format (a file format change)

Store sections as palettes on disk too, possibly with ideas from FastLanes (bit-packed
indices, patching for rare blocks such as ore in stone). That changes AC's save format, so it
needs a version bump, a loader for old saves and a decision on whether old clients may read new
saves. It is not needed for the in-memory gains above.

## Things to keep working

- Saves load unchanged and save in today's format until the later step.
- The undo stack and `setTileAndData` hooks (`ac$onRemove`, tile entities, height map).
- Mesh building off the main thread reads a consistent copy; changing a section's width while
  a mesh task reads it must not tear (copy on the main thread, as `LevelRegion.read` does now).
- AC block conversions on load, and maps that use all 256 ids.

## Check

Heap after GC and the `W:` line's bytes while flying through new terrain at render distance 64,
before and after; JFR main-thread share of `ac$finishLight` and of `setTileAndData`; light and
meshes identical to the flat layout on the same seed.
