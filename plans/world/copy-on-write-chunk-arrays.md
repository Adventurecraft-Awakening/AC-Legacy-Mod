# Copy-on-write chunk arrays (idea)

Readers on other threads would hold a chunk's block, meta and light arrays without copying them; the main
thread copies an array only when writing to one that was handed out. Not scheduled; nothing is built.

## Why

- **Mesh building.** [LevelRegion](../../src/main/java/dev/adventurecraft/awakening/client/renderer/LevelRegion.java)
  `read` copies ids, meta and light on the main thread: about 2.7% of its samples in the census flight
  (2026-12-20; ids and meta 1.6%, light 1.1%). The mesh task would do that instead, and a chunk
  meshed once and left alone never pays.
- **Saving.**
  [AsyncMcRegionChunkStorage](../../src/main/java/dev/adventurecraft/awakening/world/level/storage/AsyncMcRegionChunkStorage.java)
  `save` deep-copies the tag on the main thread, after `copyLayer` has flattened the three layers. Sharing
  saves the flattening and the copy of `blocks`, but not that of tile entity data.

## Sketch

- A one-way "shared" flag per array, set by a snapshot. The first write after it clones the array, writes
  into the clone and clears the flag. No reference counts. Only the main thread touches the flag; handing
  the snapshot to a task publishes the arrays.
- Blocks: a flag and `ensureBlocksWritable()` in
  [MixinChunk](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunk.java).
- Meta and light: a flag per section in
  [MixinDataLayer](../../src/main/java/dev/adventurecraft/awakening/mixin/world/level/chunk/MixinDataLayer.java).
  Uniform sections need none; an expanded one is a 2 KiB copy.
- Guard the in-place writers: `ac$setTileAndData`, `setBlockIDWithMetadataTemp` and `setBlocksAndData` in
  MixinChunk; `DataLayer.set` and `ac$setFlat`. Those that run before a chunk is published
  (`convertACVersion`, `NoneNullTiles`, generation) need no guard.
- `LevelRegion.read` records the arrays of the up to 9 chunks its box touches; the column copy moves into
  the mesh task. `readTileEntities` stays on the main thread.

## Risks

- **A missed writer** doesn't crash; a mesh now and then sees a value mid-update. A dev-only check could
  hash the arrays at snapshot time and before the worker reads them.
- **Whole-chunk copies.** A write after a snapshot copies 32 KiB of ids, maybe on every rebuild of a busy
  chunk. Count copies per second first. With
  [palette-compressed-chunks.md](palette-compressed-chunks.md) an id copy is 4 KiB or less, and the flag
  fits on the section's `Data` object.
