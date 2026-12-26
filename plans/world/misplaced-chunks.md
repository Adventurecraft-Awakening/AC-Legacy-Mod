# Plan: moving misplaced chunks

A chunk is misplaced when the coordinates saved in it (`xPos`, `zPos`) differ from its slot in the
region file. The game and mod don't save chunks that way. It takes a change from outside: renaming or
moving `.mcr` files to shift part of a map, an editor or converter, or a damaged file.

**Status:** not started. For now such a chunk is refused: the log has an error, an empty chunk stands
in for it, and neither copy on disk is written. See `createPlaceholder` in
[AsyncMcRegionChunkStorage](../../src/main/java/dev/adventurecraft/awakening/world/level/storage/AsyncMcRegionChunkStorage.java).

Before, as in vanilla, the loader meant to relocate the chunk but wrote the new coordinates to the
outer tag instead of `Level`. The chunk kept its old coordinates, was reloaded on every access, and
was saved over whatever belonged at them.

## What a move has to change

Setting `xPos` and `zPos` in `Level` is the easy part. Everything else with absolute coordinates has to
shift by the same offset, or the map looks right and its triggers don't work:

- Entities: `Pos`, and what else they store: `spawnX` to `spawnZ` of NPCs and `StartX` of falling
  blocks, for example.
- Tile entities: `x`, `y`, `z`, and the positions they store. Found so far: the `min`/`max` areas in
  `AC_TileEntityMinMax` and mob spawners (which also have a spawn area), camera points, and teleport
  targets. Survey every `AC_TileEntity*` first.
- Trigger areas, which are in level.dat (`triggerAreas`), not in the chunk.
- Scripts can hold coordinates as text. Those can't be shifted, only reported.

## Open questions

- Shifting a few chunks is not the same as moving a whole region: positions that point outside the
  moved part should probably stay. That needs a source and a target area, so a command or tool may
  fit better than doing it while loading.
- Which copy wins if a good chunk already is at the target?
