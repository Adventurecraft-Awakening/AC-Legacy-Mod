# Copy-on-write chunk arrays (idea)

Not scheduled; nothing is built. Readers on other threads would hold a chunk's block, meta and
light arrays without copying them, and the main thread would copy an array only when writing to
one a reader still holds.

## Why

- **Mesh building.** [LevelRegion](../../src/main/java/dev/adventurecraft/awakening/client/renderer/LevelRegion.java)
  `read` copies ids, meta and light on the main thread: about 2.7% of main-thread samples in the
  census flight (2026-12-20; ids and meta 1.6%, light 1.1%). With shared arrays the mesh task
  does the copy, and a chunk meshed once and left alone never pays.
- **Saving.**
  [AsyncMcRegionChunkStorage](../../src/main/java/dev/adventurecraft/awakening/world/level/storage/AsyncMcRegionChunkStorage.java)
  `save` deep-copies the tag on the main thread, after `copyLayer` has flattened the three
  layers. Sharing would save the copy of `blocks` and the flattening there, but not the copy of
  tile entity data.

## Sketch

- A one-way "shared" flag per array, set by a snapshot, checked on write. The first write then
  clones, writes into the clone and clears the flag. No reference counts. Only the main thread
  touches the flag, so it needn't be volatile; handing the snapshot to a task publishes the
  arrays.
- Blocks: a flag in [MixinChunk](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunk.java)
  and an `ensureBlocksWritable()`.
- Meta and light: a flag per section in
  [MixinDataLayer](../../src/main/java/dev/adventurecraft/awakening/mixin/world/level/chunk/MixinDataLayer.java).
  Uniform sections need none; an expanded one is a 2 KiB copy.
- Guard these in-place writers:
  - ids: `ac$setTileAndData`, `setBlockIDWithMetadataTemp`, `setBlocksAndData` in MixinChunk;
  - layers: `DataLayer.set` and `ac$setFlat` (it reuses the expanded section arrays).
- Writers that run before a chunk is published (`convertACVersion`, `NoneNullTiles`,
  generation) need no guard.
- `LevelRegion.read` records the ids array and layer sections of each chunk its box touches (up
  to 9); the column copy moves into the mesh task. `readTileEntities` stays on the main thread.

## Risks

- **A missed writer** doesn't crash; a mesh now and then sees a value mid-update. A dev-only
  check that hashes the arrays at snapshot time and before the worker reads them would catch it.
- **Whole-chunk copies.** A write after a snapshot copies 32 KiB of ids (2 KiB for a layer
  section). Chunks still getting updates while being meshed may pay that every rebuild. Count
  copies per second on the debug screen before deciding. With
  [palette-compressed-chunks.md](palette-compressed-chunks.md) an id copy is 4 KiB or less, and
  the flag fits on the section's `Data` object.
