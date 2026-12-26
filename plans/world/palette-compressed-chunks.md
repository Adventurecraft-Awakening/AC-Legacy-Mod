# Palette-compressed chunks

Store each 16×16×16 section's block ids as a small palette plus packed indices, as modern
vanilla does. The in-memory part keeps the save format. A palette format on disk is a later,
separate step.

## Status

Deferred by the user. Step 1 (census) is done. Steps 2–5 are not started.

Only block ids are left: meta and light are already stored per section
([MixinDataLayer](../../src/main/java/dev/adventurecraft/awakening/mixin/world/level/chunk/MixinDataLayer.java),
[ExDataLayer](../../src/main/java/dev/adventurecraft/awakening/extension/world/level/chunk/ExDataLayer.java)).
`LevelChunk.blocks` is still a flat `byte[32768]`, indexed `x << 11 | z << 7 | y`.

## Readers and writers of `blocks`

Step 2 has to route all of these through accessors.

- [MixinChunk](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunk.java):
  `spreadSkyLightBeforeLoad`, `ac$relight` (also its positional-light lambda),
  `updateLightAcrossBorder` (both chunks), `ac$setTileAndData`, `recalcHeightOnly`,
  `setBlocksAndData`, `setBlockIDWithMetadataTemp`, `getTileColumn`, `ac$findAirSections`.
- [MixinWorld](../../src/main/java/dev/adventurecraft/awakening/mixin/world/MixinWorld.java)
  `updateChunk`: random ticks read the array directly (80 reads per chunk per tick).
- [MixinWorldManager](../../src/main/java/dev/adventurecraft/awakening/mixin/world/MixinWorldManager.java)
  `importBlocksFromAC`: `convertACVersion` on the array after load.
- [MixinChunkCache](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunkCache.java):
  `chunkArrayBytes`; the empty chunk is built with a `new byte[32768]`.
- Vanilla code that uses the array directly:
  - `LevelChunk.getTile`, `recalcHeightmapOnly`, `recalcHeightmap` and `recalcHeight`.
  - `LevelChunk.onLoad`: `NoneNullTiles.replace(blocks)`.
  - `OldChunkStorage.load` assigns `blocks`, reads `blocks.length` when a layer is missing, and
    adds tile entities (`setTileEntity` checks `getTile`).
  - `OldChunkStorage.save` puts `blocks` in the tag by reference.
  - The `LevelChunk(Level, byte[], x, z)` constructor keeps the array it gets. It is called by
    the level sources,
    [AC_ChunkProviderHeightMapGenerate](../../src/main/java/dev/adventurecraft/awakening/common/AC_ChunkProviderHeightMapGenerate.java),
    `MultiplayerChunkCache.loadChunk` and `EmptyLevelChunk`.
- Worker threads:
  - `World-Gen-Worker` runs `RandomLevelSource.getChunk`: it fills the array, and
    `spreadSkyLightBeforeLoad` reads it.
  - The chunk loader in
    [AsyncMcRegionChunkStorage](../../src/main/java/dev/adventurecraft/awakening/world/level/storage/AsyncMcRegionChunkStorage.java)
    runs `OldChunkStorage.load` and `onLoad`.
  - The save worker does not read the chunk: the tag is built and deep-copied on the main thread.

Mesh building (`LevelRegion.read`) only uses `getTileColumn`.
[AC_TileEntityStorage](../../src/main/java/dev/adventurecraft/awakening/tile/entity/AC_TileEntityStorage.java)
calls `AC_Blocks.convertACVersion` on its own array, so that method stays.

## Why

- **Memory.** Most sections hold few block types; all-air ones need nothing. Chunks are no
  longer retained forever (`sweepFarChunks` in MixinChunkCache), so this is
  headroom. Before per-section light, the flat arrays at maximum render distance didn't fit the
  default heap (about 4.8 GiB for 63,504 chunks).
- **Mesh copy.** Ids and meta were about 1.6% of the main thread (census flight, step 1). That is
  all step 4 can remove from `LevelRegion.read`.
- **Per-palette tables.** Emission, opacity and other per-id lookups become per palette entry,
  so whole sections can be skipped (step 5).

## Design

- **Sections:** 8 per chunk. `@Unique ChunkSection[] ac$sections` on MixinChunk, allocated in
  `doInit` (the `<init>(Level, int, int)` tail, which every constructor reaches). `null` means
  all air. Use `@Unique` on every new field: a mixin field with a vanilla field's name merges
  in dev.
- **Index order:** `x << 8 | z << 4 | y`, y fastest, as in the chunk and in `DataLayer`
  sections, so column loops stay sequential.
- **`PalettedStorage`** (new, `world/level/chunk/`, pure Java): 4096 ids.
  - Widths 0, 1, 2, 4 and 8 bits. Width 0 has one palette entry and no index array. Width 8 has
    no palette, so it is byte-for-byte a section of today's `blocks`.
  - `byte[]` of `4096 × bits / 8`, low bits first. Widths are powers of two, so no entry spans
    two bytes.
  - `byte[]` palette of capacity `1 << bits`, searched linearly; when full, repack to the next
    width. Entries are read `& 0xFF`.
  - The palette never shrinks while loaded, so per-palette tables must be conservative: "no
    entry emits" is exact, "an entry emits" may be stale. Load rebuilds sections minimal.
  - Width, palette and array live in one object with final fields (`Data`), replaced as a whole
    on growth, so that another thread could read a consistent triple. No such reader exists
    today. Writers are the thread that owns the chunk: the generation or loader worker before
    it is cached, the main thread after.
  - API: `get(i)`, `set(i, v)` returning the old value, `bits()`, `paletteSize()`,
    `paletteValue(k)`, `isUniform()`, `copyRun(i, n, dst, off)`, `remap(byte[] table)` (on the
    palette, or on every value at 8 bits; merged entries stay duplicated), `bytes()`,
    `fromFlat` picking the smallest width.
- **`ChunkSection`** (new, same folder): the id storage, column copies into `ByteBuffer`
  (uniform → `BufferUtil.repeat`, 8 bits → bulk copy, else unpack through the palette),
  `toFlat`/`fromFlat` against chunk-order arrays, `isAir()`.
- **Meta stays apart from ids** (no combined block states):
  - `setData` is frequent (fluids, redstone, crops, AC triggers), so combined states would
    widen and churn palettes.
  - Ids stay at most 8 bits; combined states need 12.
  - Per-id tables stay per id; positional light already covers meta-dependent light.
  - Saves keep `Blocks` and `Data` separate.
- **Accessors** (on `ExChunk`, the only way in after step 2):
  - `getTile`, `getData` (overwritten), `getTileColumn`, `getDataColumn` (exist).
  - `ac$setRaw(x, y, z, id, meta)`: no hooks.
  - `ac$copyBlocks(byte[] dst)`: 32,768 bytes in chunk order, for `ChunkLight` (a per-thread
    scratch), saving, the census and the relight snapshot.
  - `ac$setBlocks(byte[] blocks, @Nullable byte[] remap)`: bulk init for constructor and load.
  - `ac$remapIds(byte[] table)`: `NoneNullTiles` and `convertACVersion` as one table
    (`nonNull[convert[id]]`, in that order).
  - `ac$blockBytes()` for `chunkArrayBytes`.
- Out-of-range y in `getTile`/`getData` returns 0, as `Level.getTile` does (today y 128 reads
  the next column). Setters may throw.

## Plan, in memory (saves unchanged)

1. **Done: census.** `ChunkCensus`, `/chunkcensus` and `scripts/chunkcensus.sh` are on
   `local/benches`, not main.
   - Results (2026-12-20): new world, render distance 124, chunks within 64 counted, 9,526
     chunks after 4 min; a second map with Vanilla terrain agreed within a point. The AC map
     with many custom blocks and the Nether were not recorded.
   - Distinct ids per section: 1 in 35.4% (all of them all air), 2 in 2.0%, 3–4 in 3.4%, 5–8 in
     39.8%, 9–16 in 19.4%, none above. States: 17–32 in 2.0%, never more than 32.
   - Meta all 0 in 85.2% of sections (77% of non-air ones).
   - Bytes per chunk (blocks and meta): flat 49,152; A (id palette + meta nibbles) 12,746; B
     (id and meta palettes) 11,870; C (combined-state palette) 10,855.
   - JFR of the same flight: `LevelRegion.read` 15.5% of main-thread samples, 78.5% of that in
     `Level.getChunk`. Copies within it: ids 6.0%, meta 4.4%, block light 4.4%, sky light 2.6%.

2. **Accessors, storage still flat** *(~200 lines, three commits)*. Route everything listed
   above through the accessors, so step 4 only swaps what is behind them.
   - **2a, AC code:** `ChunkLight` gets `ac$copyBlocks` into a per-thread scratch (the
     positional-light lambda reads the scratch); `updateLightAcrossBorder` and `updateChunk`
     use `getTile`; writes use `ac$setRaw`; `recalcHeightOnly` and `ac$findAirSections` go
     through accessors; `chunkArrayBytes` uses `ac$blockBytes`. `ChunkLight`'s signatures
     don't change.
   - **2b, vanilla `LevelChunk`:** `@Overwrite` `getTile` and `getData`. `@Redirect` the array
     read (`@At(value = "FIELD", target = "...LevelChunk;blocks:[B", args = "array=get")`) in
     `recalcHeightmapOnly`, `recalcHeightmap` and `recalcHeight`; if Mixin refuses it next to
     the existing redirects, overwrite the three (~70 lines). `@Overwrite onLoad` to
     `ac$remapIds` with our own copy of `NoneNullTiles`' table. In the existing
     `setBlocksAndData` overwrite, write ids through `ac$setRaw` (open question 3).
   - **2c, storage:** `@Overwrite OldChunkStorage.load` (~50 lines), folding in
     `importBlocksFromAC` (keep its `acVersion` and light-pending handling): read `Blocks`,
     then `ac$setBlocks(blocks, remap)`, `remap` being the AC conversion table for a chunk
     without `acVersion` in a level originally from AC. `convertACVersion(byte[])` uses the same
     table. In `save`, `@Redirect` the read of `blocks` to a fresh array from `ac$copyBlocks`,
     like `copyLayer`.
   - **Check after each commit:** `grep -rn "\.blocks\b" src/main` finds only the accessors and
     the unrelated `blocks` fields of `MemoryTesselator` and `AC_GuiEditPalette`; a dev run of
     the step 4 scenes; light, meshes and census unchanged.

3. **Section types with unit tests** *(~250 lines plus ~150 of tests, one commit, unused)*.
   `PalettedStorage`, `ChunkSection` and `PalettedStorageTest` under `src/test/java`: random
   sets against a flat reference through every width, all 256 ids in one section, column copies
   for every y-range `LevelRegion` can ask for (it crosses sections at y0 = section y − 2, 20
   high), `toFlat`/`fromFlat` round trips, `remap` merging entries, a uniform section taking a
   second value. Run `./gradlew test --offline --tests '*PalettedStorageTest'`.

4. **Switch the storage** *(~250 lines, two commits)*. Generation keeps filling a flat
   `byte[]`; the constructor converts it.
   - **4a, both:** every write goes to sections and the flat array, reads stay flat. The
     `<init>(Level, byte[], int, int)` tail and `ac$setBlocks` build the sections. A temporary
     `/chunkcheck` compares, for every loaded chunk, `toFlat` with `blocks`, and `getTileColumn`
     from both at y-ranges −2..18, 14..34, …, 110..130. It prints the mismatch count and first
     positions; a mismatch means a missed writer.
   - **4b, sections only:** reads come from sections, `blocks` is `null` after init, the shadow
     writes and `/chunkcheck` go. The empty chunk has all-null sections. `chunkArrayBytes`
     counts section bytes. The census adds real widths.
   - **Scenes** (4a with `/chunkcheck` after each, 4b by eye): new world at render distance 64,
     3 min of flight; place and break; flowing water and lava; redstone; TNT crater; falling
     sand (temporary writes); map editing with preview (`AC_MapEditing`); `/undo` and `/redo`;
     a filled chest and a sign across save, quit and reload; an AC map with ids ≥ 150; an AC
     map saved before `acVersion`; the Nether.
   - **Measure** on the census flight, before and after: JFR main-thread ms per second of
     `LevelRegion.read`, `LevelChunk.getTile`, `Level.getTile`, `OreFeature.place` (a palette
     lookup per ore block now) and `ac$finishLight`; `W:` MB; heap after GC
     (`jdk.GCHeapSummary`). No "before" ms figures are recorded yet. JFR flags:
     [async-world-generation.md](async-world-generation.md), plus
     `-XX:+DebugNonSafepoints` for line numbers. If `getTile` costs more than the copy saves,
     stop and report before step 5.

5. **Light over sections** *(~150 lines, one or two commits; see the lighting plans below)*.
   Entry points in
   [ChunkLight](../../src/main/java/dev/adventurecraft/awakening/world/level/chunk/ChunkLight.java)
   that take the chunk's sections (a snapshot of them once relight runs on a worker). Compute
   per-section flags from the palette on each call, not cached, because `Tile.lightBlock` is
   mutable: any entry emits, any has positional light, all transparent, all opaque.
   - Block light: with no emitting section, skip; otherwise seed only emitting sections.
   - Column sky light: all-transparent sections pass light down unchanged, all-opaque ones stop
     it. Keep vanilla's quirk that the column walk stops at y 1.
   - `recalcHeightmapOnly` and `recalcHeightOnly`: skip all-transparent sections from the top.
   - `ChunkLight.fill` keeps reading ids from the expanded scratch, or from an opacity scratch
     expanded from per-palette opacity.
   - **Check:** a temporary check in `ac$relight` compares sky light, block light and height map
     byte for byte with the flat path, during the step 4 flight and in a cave with torches and
     lava. Compare `ac$finishLight` ms per second with step 4's.

## Things to keep working

- Saves load and save unchanged.
- The undo stack and the order in `ac$setTileAndData`: write, `ac$onRemove`, heightmap and
  light, `onPlace`. `setTileEntity` checks `getTile`, also during load.
- Mesh tasks read only the main-thread copy, never sections.
- AC id conversion on load, `NoneNullTiles`, maps using all 256 ids.
- `EmptyLevelChunk` (column readers see null sections).
- Multiplayer chunk data (`setBlocksAndData`), unless open question 3 drops it.
- Light computed on world-generation workers: the scratch is per thread.
- `ac$findAirSections` and `ac$isSectionAir`, used to skip meshing air sections.

## Open questions

1. **Meta layout.** Settled: per section in `DataLayer` (MixinDataLayer). A meta palette
   (layout B) would save another 7% of blocks plus meta and would replace that storage.
2. **Null `blocks` after the switch?** Recommended: yes, so a missed reader fails at once.
3. **Multiplayer** (needs the user). The title screen's button still works when logged in.
   Recommended: keep it working, it's small; smoke test only if a b1.7.3 server is at hand.
4. **Where to expand `Blocks` for saving.** Recommended: in `OldChunkStorage.save` on the main
   thread, like `copyLayer`. It costs one extra pass over 32 KiB per saved chunk (the sweep
   saves up to 256 per tick); measure it on the census flight.
5. **A 3-bit width** (needs the user). It would save about 520 bytes in each 5–8 section, 13% of
   layout A's bytes, over the 10% bar set for it. But entries would then span bytes.
6. **Light in sections.** Done, in MixinDataLayer: one value for a uniform section, else 2 KiB.
   Patched values or 1/2-bit palettes were ruled out: they would save another 2–5% of light bytes.
   Sections expanded by edits stay expanded until relit or reloaded; revisit if the debug screen's
   `W:` line drifts up while playing in one place.
7. **Test maps** (needs the user): which AC map with ids ≥ 150, and which saved before
   `acVersion`, for the step 4 scenes?

## Lighting plans

Step 2 can land before or after any of them.

- [breadth-first-light-engine.md](../lighting/breadth-first-light-engine.md): its steps 2–3 read
  blocks per neighbour, which step 4 makes a palette lookup; measure the engine against that.
  Its step 5 (published light copy) belongs on a per-section object next to `ChunkSection`.
- [final-relight-off-main-thread.md](../lighting/final-relight-off-main-thread.md): its step 6
  snapshot should use `ac$copyBlocks`, or after step 4 copy the sections' `Data` objects. Step 5
  here then works from that snapshot. Whichever changes `ChunkLight` second rebases.
- Light and meta sections (MixinDataLayer) use the same in-section order, so `ChunkSection` can hold
  their arrays.

## Proposals (not planned)

- Skip random ticks in sections with no tickable palette entry.

## Later: saved format

Palettes on disk, possibly with FastLanes-style bit-packing and patching for rare blocks. It
changes AC's save format: version bump, a loader for old saves, and a decision on old clients
reading new saves. Not needed for the in-memory gains.
