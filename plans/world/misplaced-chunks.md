# Plan: moving misplaced chunks

A chunk is misplaced when its saved coordinates (`xPos`, `zPos`) differ from its slot in the region file.
Only a change from outside does that: renamed or moved `.mcr` files, an editor or converter, or damage.

**Status:** not started. For now such a chunk is refused: an error in the log, an empty chunk in its place,
and neither copy on disk is written. See `createPlaceholder` in
[AsyncMcRegionChunkStorage](../../src/main/java/dev/adventurecraft/awakening/world/level/storage/AsyncMcRegionChunkStorage.java).
Vanilla's attempt to relocate wrote to the wrong tag, so the chunk was saved over whatever belonged at its
old coordinates.

## What a move has to change

Besides `xPos` and `zPos` in `Level`, everything with absolute coordinates has to shift, or the map looks
right and its triggers don't work:

- Entities: `Pos`, and what else they store, for example `spawnX` to `spawnZ` of NPCs and `StartX` of
  falling blocks.
- Tile entities: `x`, `y`, `z`, and stored positions. Found so far: the `min`/`max` areas in
  `AC_TileEntityMinMax` and mob spawners (also a spawn area), camera points and teleport targets. Survey
  every `AC_TileEntity*` first.
- Trigger areas, which are in level.dat (`triggerAreas`).
- Coordinates in scripts can only be reported.

## Open questions

- When a whole region moves, positions that point outside it should probably stay. That needs a source and
  a target area, so a command or tool may fit better than doing it while loading.
- Which copy wins if a good chunk already is at the target?
