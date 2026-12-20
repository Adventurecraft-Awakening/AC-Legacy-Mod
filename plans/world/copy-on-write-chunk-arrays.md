# Copy-on-write chunk arrays (idea)

Not scheduled. Let readers on other threads hold a chunk's block, data and light arrays without
copying them, and make the main thread copy an array only when it writes to one that a reader
still holds.

## Why

- **Mesh building.** `LevelRegion.read` copies blocks, data and both light layers column by
  column on the main thread: about 2.7% of main-thread samples in the census flight (ids
  and meta 1.6%, light 1.1%; the rest of `LevelRegion.read` is `Level.getChunk`). With
  shared arrays the main thread only takes references, and the mesh task does the copy. A
  chunk that is generated, meshed once and left alone (most chunks while flying) never pays.
- **Saving.** `AsyncMcRegionChunkStorage.save` builds the tag on the main thread and clones
  the five arrays that `OldChunkStorage.save` puts in by reference (about 82 KiB per chunk).
  Marking them shared instead removes that copy.

## Sketch

- A one-way "shared" flag per array: set when a snapshot takes the array, checked on write.
  The first write after a snapshot clones the array, writes into the clone and clears the
  flag; readers keep the old array until they drop it. No reference counts. Only the main
  thread touches the flag, so it needn't be volatile; handing the snapshot to a task
  publishes the arrays.
- Blocks: a flag in `MixinChunk` and an `ensureBlocksWritable()`. Data and light: the flag
  inside `DataLayer` (a mixin, `@Mutable` on its final `data`), with `DataLayer.set`
  overwritten so every vanilla `setData` and `setLight` goes through it.
- Raw-array writers need the guard: the two block writes in `MixinChunk`, `ac$finishLight`
  (once per array), the border light step, the clear-water relight in `MixinGameOptions`, and
  vanilla's multiplayer `setBlocksAndData`. Writers that run before a chunk is published
  (`convertACVersion`, `NoneNullTiles` in `onLoad`, generation) don't.
- `LevelRegion.read` records the four arrays of each chunk its box touches (up to 9) and the
  column copy moves into the mesh task, with column readers that take arrays.
  `readTileEntities` stays on the main thread.

Estimate with today's flat arrays: about 130–150 lines in two commits (flag and guards, with
the save path using it; then the mesh snapshot).

## Risks

- **A missed writer** doesn't crash; a mesh now and then sees a block or light value
  mid-update. A dev-only check that hashes the arrays at snapshot time and before the worker
  reads them would catch it.
- **Whole-chunk copies.** With flat arrays a write after a snapshot copies 32 KiB (blocks) or
  16 KiB (one layer). Chunks still getting border light updates while being meshed would pay
  that every rebuild, possibly more than today's copy per mesh. Count copies per second on
  the debug screen before deciding. With per-section storage from
  [palette-compressed-chunks.md](palette-compressed-chunks.md), a copy is 4 KiB or less, and
  the flag fits on the section's `Data` object, which is already swapped whole when it grows.
