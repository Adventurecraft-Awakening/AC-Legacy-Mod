# Palette-compressed chunks

Store each chunk section as a small palette of the blocks it holds plus packed indices into it,
the way modern vanilla does. The in-memory part can be done any time, since saves keep their
format. Changing the saved format is a later, separate step.

## Today (verified in code, 2026-12-20; storage and save lines updated 2026-12-21)

Since 2026-12-21 meta and light are stored per section
([section-light-compression.md](../lighting/section-light-compression.md)), and saves build
the tag on the main thread and deep-copy it. Where a line below says `data`, `chunk.data.data`
or `ac$copyData`, read it as that plan's `DataLayer` accessors; the steps below still name the
old flat meta array, and only the block ids are left to convert.

- `LevelChunk` holds `blocks` as a flat `byte[32768]` indexed `x << 11 | z << 7 | y`, plus three
  `DataLayer`s (meta, sky light, block light) and a 256-byte height map. Since per-section light
  and meta ([section-light-compression.md](../lighting/section-light-compression.md)),
  `MixinDataLayer` stores each layer per section of 16 heights: one value where the section is
  uniform, else 2 KiB. That took the arrays from about 80 KiB to about 40 KiB per chunk (the
  light plan has the census figures). `ChunkCacheStats` counts these sizes for the `W:` line
  (`MixinChunkCache.chunkArrayBytes`, through `ExDataLayer.ac$bytes`). Only ids are still a flat
  array, so the rest of this plan is about ids and the id-side readers below.
- **Direct readers and writers of `blocks` in AC code:**
  - `MixinChunk`, 12 lines: `spreadSkyLightBeforeLoad` and `ac$finishLight` pass the array to
    `ChunkLight.spread` and `ChunkLight.columnSky`; `ac$finishLight`'s emission loop reads every
    block; `updateLightAcrossBorder` reads `this.blocks` and the neighbour's `other.blocks`;
    `ac$setTileAndData` and `setBlockIDWithMetadataTemp` write; `recalcHeightOnly` reads;
    `getTileColumn` copies.
  - `MixinWorld.updateChunk` (random ticks, 80 reads per chunk per tick). It replaces vanilla's
    `Level.tickTiles`, so vanilla's own read there is dead code.
  - `MixinWorldManager` (a mixin on `OldChunkStorage`) runs `AC_Blocks.convertACVersion` on the
    array right after `load` assigns it. `AC_TileEntityStorage.load` also calls
    `convertACVersion`, on its own block array, so that method has to stay.
  - `MixinChunkCache`: `chunkArrayBytes` (stats), and the empty chunk is built with a
    `new byte[32768]`.
- **Vanilla code that still reads or writes `blocks` directly** (the old list missed all of it):
  - `LevelChunk.getTile`; `recalcHeightmapOnly` (called by `ac$finishLight`), `recalcHeightmap`
    (column sky light inline; called after generation and by `OldChunkStorage.load` when sky
    light is missing) and the private `recalcHeight`. AC only injects into or redirects inside
    these three.
  - `LevelChunk(Level, byte[], x, z)` keeps the array it gets. Callers: `RandomLevelSource`,
    `SkyLevelSource`, `HellRandomLevelSource`, `AC_ChunkProviderHeightMapGenerate`,
    `MultiplayerChunkCache.loadChunk`, and the `EmptyLevelChunk`s of the chunk caches.
    `RandomLevelSource.getChunk` runs on `World-Gen-Worker` (`MixinRandomLevelSource$clone`).
  - `LevelChunk.onLoad` runs `NoneNullTiles.replace(blocks)` (ids with no `Tile` become air).
    Called from `AsyncMcRegionChunkStorage`'s loader (a worker thread) and
    `MixinChunkCache.onSourceLoad`.
  - `OldChunkStorage.load` assigns `blocks` and builds the layers from the tag's arrays, reads
    `blocks.length` when a layer is missing, and adds tile entities (whose `setTileEntity` checks `getTile`). It runs on the
    loader thread.
  - `OldChunkStorage.save` runs on the main thread (`AsyncMcRegionChunkStorage.save`) and puts
    `chunk.blocks` into the tag *by reference*, as it does the tile entities' arrays. The
    finished tag is then deep-copied (`ExCompoundTag.copy()`) before the save worker
    (`LevelChunkSaver`) gets it, so a block written after `save` returns is not in that save and
    no block is seen half-written. `MixinWorldManager.copyLayer` redirects the three layer
    reads in `OldChunkStorage.save` to a flat copy of each layer, so the layers' per-section
    storage never reaches the tag.
  - `LevelChunk.setBlocksAndData` (client, multiplayer `BlockRegionUpdatePacket`) copies into
    `blocks` with `System.arraycopy` and writes the three layers through a flat copy
    (`setLayerColumns`). `getBlocksAndData` is server-only.
- **Users of the meta layer:** it is a `DataLayer` now, with `data` null, so nothing reads the
  array directly. Vanilla `getData`, `setBlocksAndData`, `OldChunkStorage` load and save; AC's
  `setData` and `setTile` overwrites, `ac$setTileAndData`, `setBlockIDWithMetadataTemp`,
  `getDataColumn` (`BLOCK_META`) and `chunkArrayBytes` all go through `get`/`set` or the
  `ExDataLayer` accessors (`ac$copyColumn`, `ac$copyFlat`, `ac$setFlat`).
- **Not affected** (they go through `Level`, `getTile`/`getData` or `ac$setTileAndData`): the
  undo stack (`AC_BlockEditAction`, `recordChange`), `BlockIdLayer`/`BlockMetaLayer`, scripts
  (nothing in `script/` reaches a chunk), `Region.getTileColumn`, decoration.
- `setBlockIDWithMetadataTemp` writes a block with no hooks; `AC_MapEditing` (preview) and
  `MixinFallingBlockRenderer` write a block and put the old one back within a frame.
- Mesh building reads through `getTileColumn` and `getDataColumn` (`LevelRegion.read`), so only
  those two methods depend on the layout. It copies four layers: block ids column by column,
  and the three nibble layers (block light, sky light, meta) section by section
  (`ExDataLayer.ac$copyColumns`; a uniform section is one repeat). Only the id copy is still
  flat, so a palette matters for ids; meta and light are done. The census flight (step 1) split
  the read's time between the layers.
- `ac$finishLight` builds a 256-entry emission table per call (`ChunkLight.emissionTable()`), so
  it calls `getBlockLightValue` only for blocks whose light depends on their position
  (`AC_BlockLightBulb`, `AC_BlockRedstonePower`, trigger blocks).

## Why

- **Memory.** Most sections hold a few block types and many hold one (air, stone). A one-entry
  section needs no indices at all. With the unload sweep ([chunk-cache-unloading.md](chunk-cache-unloading.md))
  the heap no longer grows, so this is about headroom: at the maximum render distance the flat
  arrays alone don't fit the default heap (about 4.8 GiB for 63,504 chunks).
- **Copying world data for meshes.** `LevelRegion.read`, which copies a section's blocks,
  data and light into the mesh builder on the main thread, looked like 32% of main-thread
  samples in the 2026-12-19 flight, but most of that is `Level.getChunk` generating and
  decorating chunks inside it. The census flight (step 1) put the copies themselves at about
  1.6% of main for ids and meta and 1.1% for light. With palettes, a single-entry section
  copies as one value, and others copy indices plus a small palette.
- **Per-palette tables.** Anything looked up per block id becomes a lookup per palette entry:
  - Emission: a section where no entry emits light and none has positional light has nothing to
    seed, so the seeding loop skips it instead of getting cheaper.
  - Opacity (`Tile.lightBlock`): an all-air section is fully transparent, so column sky light
    can fill straight through it; a section of only opaque blocks stops light at its border.
  - The same applies to other per-id properties (`neighborLit`, render shape, tickability).

## Design (settled from code reading)

- **Sections:** 8 per chunk (the world is 128 high). `@Unique ChunkSection[] ac$sections` on
  `MixinChunk`, allocated in `doInit` (the `<init>(Level, int, int)` tail, which every
  constructor reaches). `null` means all air with meta 0, so empty sky sections cost nothing.
  Use `@Unique` on every new field: a mixin field with a vanilla field's name merges in dev.
- **Index order inside a section:** `x << 8 | z << 4 | y`, y fastest, the same order as the
  chunk's. A column within a section is 16 consecutive entries, so column readers
  (`getTileColumn`, heightmap scans, `ChunkLight`'s column loops) stay sequential.
- **`PalettedStorage`** (new, `world/level/chunk/PalettedStorage.java`, pure Java, no Minecraft
  types): 4096 small ints with a `maxBits` (8 for ids, 4 for meta).
  - Widths 0, 1, 2, 4 and `maxBits`. At width 0 the palette's one entry is the value of every
    index and there is no index array. At `maxBits` the values are stored directly and there is
    no palette, so 8-bit ids are byte-for-byte a section's slice of today's `blocks`, and 4-bit
    meta is a slice of today's `DataLayer`.
  - Packed into a `byte[]` of `4096 × bits / 8` bytes, low bits first within a byte (as
    `DataLayer` stores nibbles). Widths are powers of two, so an entry never spans two bytes.
  - The palette is a `byte[]` of capacity `1 << bits` and a size. `set` searches it linearly
    (at most 16 entries); a value that isn't there is appended, and when the palette is full
    the storage grows to the next width by repacking all 4096 entries once.
  - The palette is never shrunk while the chunk is loaded: it is a superset of the values
    present. Sections are rebuilt minimal on load. Every per-palette table (step 5) must
    therefore be conservative: "no entry emits" is exact, "an entry emits" may be stale.
  - Width, palette and packed array live together in one small object with final fields
    (`Data`), replaced as a whole when the width grows. A reader on another thread would read
    the reference once per section and always see a matching width, palette and array; a value
    written meanwhile may or may not be seen. No such reader exists today (the save worker gets
    a deep copy of the tag), but the rule keeps one possible.
    Writers are the thread that owns the chunk: the generation or loader worker before the
    chunk is in the cache, the main thread after.
  - API: `get(int i)`, `set(int i, int v)` returning the old value, `bits()`, `paletteSize()`,
    `paletteValue(int k)`, `isUniform()`, `copyRun(int i, int n, byte[] dst, int off)` for a
    y-run of ids, `copyNibbleRun(...)` for meta, `remap(byte[] table)` (applied to the palette,
    or to every value at `maxBits`; entries that merge stay duplicated), `bytes()`, and static
    `fromFlat` builders that pick the smallest width.
- **`ChunkSection`** (new, `world/level/chunk/ChunkSection.java`): an id storage and the meta
  storage (see open question 1), `getId`/`getMeta`/`set`, column copies into `ByteBuffer` and
  `NibbleBuffer` (uniform storage → `BufferUtil.repeat`/`NibbleBuffer.repeat`; `maxBits` → bulk
  copy; otherwise unpack 16 entries through the palette), `toFlat`/`fromFlat` against the
  chunk-order arrays, `isAir()`.
- **Metadata stays apart from ids** (not one id-and-data state as in modern vanilla):
  - `setData` is frequent (fluid levels, redstone power, crops, AC triggers); with combined
    states each new level is a new palette entry and palettes widen and churn.
  - Ids stay ≤ 8 bits, so the direct width is today's layout; combined states need 12 bits.
  - Emission, opacity and the other per-id tables stay per id; positional light already covers
    meta-dependent light.
  - Saves keep `Blocks` and `Data` separate, so expanding for a save is two plain copies.
  - Whether meta is a plain nibble array (null when all zero) or a second `PalettedStorage`
    with `maxBits` 4 is open question 1; the census decides.
- **Chunk accessors** (on `ExChunk`, implemented in `MixinChunk`), the only way in after step 2:
  - `getTile`, `getData` (vanilla names, overwritten), `getTileColumn`, `getDataColumn` (exist).
  - `ac$setRaw(x, y, z, id, meta)` and `ac$setRawData(x, y, z, meta)`: no hooks.
  - `ac$copyBlocks(byte[] dst)` (32,768 bytes, chunk order) and `ac$copyData(byte[] dst)`
    (16,384 bytes of nibbles): for `ChunkLight` (into a per-thread scratch), saving, the census
    and the relight snapshot of [final-relight-off-main-thread.md](../lighting/final-relight-off-main-thread.md).
  - `ac$setBlocks(byte[] blocks, @Nullable byte[] data, @Nullable byte[] remap)`: bulk init from
    flat arrays for the constructor, load and `setBlocksAndData`.
  - `ac$remapIds(byte[] table)`: `NoneNullTiles` and `convertACVersion` as one 256-entry table
    (`nonNull[convert[id]]`, in that order, as load applies them today).
  - `ac$blockBytes()` for `chunkArrayBytes`.
- **Out-of-range y** in `getTile`/`getData` returns 0 (like `Level.getTile`); today y = 128 reads
  the next column's y 0. Setters let it throw.

## Plan, in memory (saves unchanged)

1. **Measure first.** *(~150 lines, one commit; keep it, it re-measures after step 4.)*
   - **Census command** `/chunkcensus`, registered in `ServerCommands.registerCommands` next to
     `scriptstats`. It needs the loaded chunks: add `ExChunkCache.ac$forEachLoaded(Consumer<LevelChunk>)`,
     implemented in `MixinChunkCache` over `this.chunks`, skipping `null` and `emptyChunk`.
     The scan goes in `world/level/chunk/ChunkCensus.java` and reads `chunk.blocks` and
     `chunk.data.data` directly (step 2 moves it to `ac$copyBlocks`/`ac$copyData`).
   - Per 16×16×16 section of every loaded chunk, count distinct ids (a 256-bit set), distinct
     metas (16-bit set) and distinct id-and-meta states (4096-bit set). Histograms for each in
     buckets 1, 2, 3–4, 5–8, 9–16, 17–32, 33+. Also: all-air sections; sections with every meta
     0; for the lighting plans, sections whose sky light is all 15 or all 0 and whose block
     light is all 0.
   - Bytes under each layout, payload plus 16 bytes per array or object header:
     flat (6,144 per section); **A** id palette + meta nibble array, null when all zero;
     **B** id palette + meta palette; **C** one id-and-meta state palette (widths 0, 1, 2, 4, 8,
     then 16-bit direct). Ids at width `w`: `4096 × w / 8` bytes plus a palette of `2^w` bytes
     (no palette at 8 bits); all-air sections cost 0 in A and B.
   - Output: the full table to the log (`ACMod.LOGGER.info`), a one-line summary to chat
     (`source.getClient().gui.addMessage`): sections, % all air, % one id, MiB flat / A / B / C,
     and the scan time. It scans on the main thread and freezes the game for a second or two at
     render distance 64 (a guess: about 0.5 G block reads; the printed time says).
   - **Run** (when no one is timing):
     `./gradlew runClient --offline` with the JFR flags from
     [async-world-generation.md](async-world-generation.md) (add
     `-XX:+UnlockDiagnosticVMOptions -XX:+DebugNonSafepoints` for line numbers). New world,
     render distance 64: `/chunkcensus` at spawn once loading settles, fly about 3 minutes in a
     straight line, `/chunkcensus` again. Then the same in an AC map with many custom blocks,
     and once in the Nether. Write the numbers into this plan.
   - **JFR split:** `java scripts/JfrProfile.java <jfr> main lambda$read$0` splits the slice
     consumer of `LevelRegion.read` by its own line: 129 block light, 132 sky light, 135 meta,
     138 ids. (The synthetic name is a guess; the inclusive list shows the real one.) Also note
     main-thread ms per second for `LevelRegion.read`, `LevelChunk.getTile`, `Level.getTile`,
     `OreFeature.place` and `ac$finishLight`: the baseline for step 4.
   - **Decides:** open questions 1 and 5, and how much of the copy step 4 can remove.
   - **Results** (the census is a temporary tool that is not part of these PRs; run with
     `scripts/chunkcensus.sh` on a new world: render
     distance 124, chunks within 64 counted, 9,526 chunks after 4 min; a second map with
     Vanilla terrain agreed within a point). Light results are in
     [section-light-compression.md](../lighting/section-light-compression.md).
     - Distinct ids per section: 1 in 35.4% (every one of them all air; no section is all one
       other block), 2 in 2.0%, 3–4 in 3.4%, 5–8 in 39.8%, 9–16 in 19.4%, more in none. States:
       17–32 in 2.0%, never more than 32.
     - Meta all 0 in 85.2% of sections, so in 77% of the non-air ones.
     - Bytes per chunk (blocks and meta): flat 49,152; A 12,746; B 11,870; C 10,855.
     - Open question 1: A, by its own rule (B saves another 7%). Open question 5: 3-bit ids
       would save about 520 bytes in each 5–8 section, 13% of A's bytes, which is over the 10%
       bar. It needs the user's decision, since entries would then span bytes.
     - JFR of the same flight: `LevelRegion.read` is 15.5% of main-thread samples, but 78.5% of
       that is `Level.getChunk` (generating and decorating chunks on the spot). The copies are
       ids 6.0%, meta 4.4%, block light 4.4% and sky light 2.6% of it. So ids and meta are
       about 1.6% of the main thread, which is all step 4 can remove from the read.

2. **Accessors, flat storage kept.** *(~200 lines, three commits.)* Route every reader and
   writer of `blocks` and `data` in the Today list through the accessors above, implemented on
   the flat arrays, so behaviour is unchanged and step 4 only swaps what is behind them.
   - **2a, AC code:** `MixinChunk` (light calls get `ac$copyBlocks` into a `ChunkLight` per-thread
     scratch; the emission loop reads the scratch; `updateLightAcrossBorder` uses `getTile` on
     both chunks; writes go through `ac$setRaw`/`ac$setRawData`; `recalcHeightOnly` uses
     `getTile`; `getTileColumn`/`getDataColumn` keep reading the arrays, being accessors),
     `MixinWorld.updateChunk` (`chunk.getTile(lX, lY, lZ)`), `chunkArrayBytes`
     (`ac$blockBytes`), `ChunkCensus`. `ChunkLight`'s signatures don't change, so the lighting
     plans can change it independently.
   - **2b, vanilla `LevelChunk`:** `@Overwrite` `getTile` and `getData` (same bodies for now).
     One `@Redirect` of the array element read (`@At(value = "FIELD", target = "...LevelChunk;blocks:[B",
     args = "array=get")`) in `recalcHeightmapOnly`, `recalcHeightmap` and `recalcHeight`, to a
     helper taking the flat index; if Mixin refuses it next to the existing redirects in
     `recalcHeight`, overwrite the three (~70 lines). `@Overwrite onLoad` to
     `ac$remapIds(NONE_NULL)` (our own copy of `NoneNullTiles`' table, built the same way).
     `@Overwrite setBlocksAndData` to write ids and meta through `ac$setRaw` per column, light as
     today (~30 lines; see open question 3).
   - **2c, storage:** `@Overwrite OldChunkStorage.load` (~50 lines), folding in
     `MixinWorldManager.importBlocksFromAC`: read `Blocks` and `Data` from the tag, then
     `ac$setBlocks(blocks, data, remap)`, where `remap` is `AC_Blocks`' conversion as a table
     when the chunk has no `acVersion` and the level is originally from AC, else null; the rest
     as vanilla. `convertACVersion(byte[])` stays for `AC_TileEntityStorage`, built on the same
     table. In `save`, `@Redirect` the read of `LevelChunk.blocks` to a fresh array from
     `ac$copyBlocks`, as `MixinWorldManager.copyLayer` does for the layers (on the main thread,
     before the tag's deep copy; open question 4). Meta already saves through `copyLayer`.
   - **Check after each commit:** `grep -rn "\.blocks\b\|chunk\.data\b" src/main` finds only the
     accessors (plus the unrelated `blocks` fields of `MemoryTesselator` and
     `AC_GuiEditPalette`); a dev run of the step 4 scenes; light, meshes and `/chunkcensus`
     unchanged.

3. **The section type, with unit tests.** *(~250 lines plus ~150 of tests, one commit; nothing
   uses it yet.)* `PalettedStorage` and `ChunkSection` as in Design, and
   `src/test/java/dev/adventurecraft/awakening/world/level/chunk/PalettedStorageTest.java`:
   random sets against a flat reference array through every width (0 → 1 → 2 → 4 → 8, and
   0 → … → 4 for meta), all 256 ids in one section, column copies for every y-range a
   `LevelRegion` read can ask for (sections are crossed at y0 = section y − 2, 20 high),
   `toFlat`/`fromFlat` round trips, `remap` that merges entries, and a uniform section that
   takes a second value. Run with `./gradlew test --offline --tests '*PalettedStorageTest'`.

4. **Switch the storage.** *(~250 lines, two commits.)*
   - **4a, sections next to the flat arrays.** Every accessor that writes, writes both; reads
     still come from the flat arrays. The constructor tail (`<init>(Level, byte[], int, int)`)
     and `ac$setBlocks` build sections from the flat arrays. Add a temporary `/chunkcheck`
     that compares, for every loaded chunk, `toFlat` of the sections against `blocks` and
     `data`, and `getTileColumn`/`getDataColumn(BLOCK_META)` from both for every column at
     y-ranges −2..18, 14..34, …, 110..130; it prints the mismatch count and the first few
     positions. A writer the accessors missed shows up here as a mismatch.
   - **4b, sections only.** Reads come from sections; `blocks` and `data` are set to `null`
     after init (open question 2), the shadow writes and `/chunkcheck` go. The empty chunk
     keeps all-null sections. `chunkArrayBytes` counts section bytes, so the `W:` MB shows the
     new memory, and `/chunkcensus` adds the real widths. `ac$copyBlocks` expands sections into
     the scratch for `ChunkLight` until step 5.
   - **Scenes** (for 4a with `/chunkcheck` after each, again for 4b by eye): new world at render
     distance 64, fly 3 minutes; place and break blocks; water and lava flowing (meta churn);
     redstone; a TNT crater; falling sand (`MixinFallingBlockRenderer`'s temporary writes); map
     editing with its preview (`AC_MapEditing`); `/undo` and `/redo`; a chest and a sign placed,
     filled, the world saved, quit and reloaded; an AC map using ids ≥ 150; an AC map saved
     before `acVersion` (exercises the conversion table); the Nether (`hasCeiling`,
     `HellRandomLevelSource`).
   - **Measure after 4b,** the same flight as step 1: JFR main-thread ms per second of
     `LevelRegion.read`, `LevelChunk.getTile`, `OreFeature.place` (decoration does a
     `getTile`/`setTile` per ore block, now a section and palette lookup), `ac$finishLight`;
     `W:` MB; heap after GC (`jdk.GCHeapSummary`). If `getTile` costs more than the copy saves,
     stop and report before step 5.

5. **Light over sections.** *(~150 lines, one or two commits; depends on the lighting plans,
   see below.)* Section-aware entry points in `ChunkLight`, taking the chunk's `ChunkSection[]`
   (a snapshot of it when [final-relight-off-main-thread.md](../lighting/final-relight-off-main-thread.md)
   has moved the relight to a worker), with per-section flags computed from the palette at the
   time of the call (not cached: `Tile.lightBlock` is a mutable table): any entry emits, any has
   positional light, all entries transparent, all opaque.
   - Block light: if no section has an emitting entry, block light is all 0 and the spread is
     skipped; otherwise seed only sections with emitting entries.
   - Column sky light: all-transparent sections pass light down unchanged (fill 16 nibbles);
     all-opaque sections stop it. Keep vanilla's quirk that the column loop stops at y 1.
   - Heightmap scans (`recalcHeightmapOnly`, `recalcHeightOnly`): skip all-transparent sections
     from the top.
   - `spread` keeps reading ids from the expanded scratch, or an opacity scratch expanded from
     per-palette opacity (saves the `Tile.lightBlock` lookup in `raise`).
   - **Check:** a temporary dev check in `ac$finishLight` that also runs today's flat path on a
     copy and compares the sky light, block light and height map byte for byte, logging
     mismatching chunks, during the step 4 flight and in a cave with torches and lava; then
     remove it. JFR: `ac$finishLight` ms per second against step 4's.

Steps 5 and 6 of the earlier outline (generation and loading build sections, saving expands
them) are part of steps 2c and 4: the switch can't land without them. Generation keeps filling
a flat `byte[]` (caves and surfaces work on it); converting it once in the constructor is the
direct way.

## Things to keep working

- Saves load unchanged and save in today's format until the later step: `Blocks` comes from
  `ac$copyBlocks`, which `/chunkcheck` compares against the flat array in 4a. `Data` already
  comes from `copyLayer`.
- The undo stack (it records `getTile`/`getData` before a write) and the `ac$setTileAndData`
  order: write, `ac$onRemove` of the old tile, heightmap and light, `onPlace` of the new one.
  `setTileEntity` checks `Tile.isEntityTile[getTile(...)]`, also during load.
- Mesh building off the main thread reads a consistent copy: `LevelRegion.read` copies on the
  main thread, so no mesh task reads sections. The save worker reads only the tag's deep copy,
  so it reads no sections either.
- AC block conversions on load (`convertACVersion`, also for `AC_TileEntityStorage`),
  `NoneNullTiles`, and maps that use all 256 ids (palette entries are bytes read `& 0xFF`).
- `EmptyLevelChunk` (vanilla overrides `getTile` and `setTileAndData`; MixinChunk's column
  readers see null sections).
- Multiplayer chunk data (`setBlocksAndData`), if open question 3 says it stays.
- Chunk light computed on world-generation workers (`spreadSkyLightBeforeLoad`): the scratch is
  per thread.

## Check

Heap after GC and the `W:` line's bytes while flying through new terrain at render distance 64,
before and after; JFR main-thread share of `LevelRegion.read`, `getTile`, `OreFeature.place`,
`ac$finishLight` and `setTileAndData`; `/chunkcheck` clean in 4a; light identical to the flat
path (step 5's check).

## Open questions (with recommendations)

1. **Meta: plain nibble array (A) or a second palette (B)?** Answered for now by the light
   plan: meta is stored per section there (A at section granularity), so only ids are left
   here. B would replace that storage. The rest of this entry is the original reasoning.
   Combined states (C) are ruled out above; the census still counts them, to show what they would save. Recommendation: A if
   most non-air sections have all-zero meta (it is the least code); B if A leaves much meta
   memory (a guess: tall grass and leaves put non-zero meta in most surface sections), since B
   is the same `PalettedStorage` with `maxBits` 4, about 10 more lines. Decide on the census.
2. **Null `blocks` and `data` after the switch, or keep stale arrays?** Recommendation: null.
   A reader the accessors missed then fails at once instead of reading stale blocks; 4a's
   check makes that unlikely.
3. **Multiplayer (`setBlocksAndData`, `MultiplayerChunkCache`):** the title screen's
   Multiplayer button still works when logged in. Keep it working (~30 lines in 2b, smoke test
   only if a b1.7.3 server is at hand) or declare it unsupported? Recommendation: keep it; it's
   small. Needs the user.
4. **Where to expand `Blocks` for saving?** The tag is built on the main thread and deep-copied
   before the worker writes it, so the worker never reads a section. Expanding in
   `OldChunkStorage.save` (main thread) adds a 32 KiB array that the deep copy then copies
   again; the by-reference `blocks` is copied once today, so that is one extra pass over 32 KiB
   per saved chunk (the sweep saves up to 256 per tick). Recommendation: expand there, like
   `copyLayer` does for the layers, and measure the extra pass in step 1's flight.
5. **A 3-bit width?** Only if the census's 5–8 bucket is a large share of non-uniform sections
   and 3 bits would save over 10% of section bytes. Recommendation: no, powers of two keep
   entries within a byte.
6. **Light in sections** (uniform sky and block light per section, or the per-section light
   arrays of [breadth-first-light-engine.md](../lighting/breadth-first-light-engine.md) step 5):
   not in this plan; the census sizes it. Recommendation: leave it to the lighting plan, on top
   of `ChunkSection`.
7. **Test map:** which AC map with ids ≥ 150, and which map saved before `acVersion`, should the
   step 4 scenes use? Needs the user.

## Depends on, and is depended on by, the lighting plans

- [breadth-first-light-engine.md](../lighting/breadth-first-light-engine.md) step 1 changes
  `ChunkLight.spread`'s queue entries; step 2 here leaves `ChunkLight`'s signatures alone, so
  either can go first. Step 5 here changes how `spread` gets its blocks: land it after that
  step 1, or rebase one onto the other.
- The engine's steps 2–3 read opacity and emission per neighbour through `getTile`, which step
  4 here makes a section and palette lookup; measure the engine against that.
- The engine's step 5 (per-section light arrays with a published copy) needs a per-section
  object; put it next to `ChunkSection` (same index), after step 4 here. The `Data` publishing
  rule here is the same pattern.
- [final-relight-off-main-thread.md](../lighting/final-relight-off-main-thread.md) step 6
  snapshots `blocks`: it should use `ac$copyBlocks` (from step 2 here), which works with either
  storage; after step 4 a cheaper snapshot copies the sections' `Data` objects. Step 5 here then
  has to work from that snapshot, not the live chunk.

## Proposals (not planned)

- **Per-section light compression may save more memory than block palettes.** Light was 32 of
  the 80 KiB per chunk, and sky light is mostly all 15 or all 0 within a section. Done in
  [section-light-compression.md](../lighting/section-light-compression.md), from step 1's census.
- **Skip random ticks** in sections with no tickable palette entry (`MixinWorld.updateChunk`
  reads 80 blocks per chunk per tick today).

## Later: saved format (a file format change)

Store sections as palettes on disk too, possibly with ideas from FastLanes (bit-packed
indices, patching for rare blocks such as ore in stone). That changes AC's save format, so it
needs a version bump, a loader for old saves and a decision on whether old clients may read new
saves. It is not needed for the in-memory gains above.
