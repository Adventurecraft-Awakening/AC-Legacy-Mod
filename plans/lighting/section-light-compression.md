# Section light compression

Store each 16×16×16 section of a chunk's light as one value when all its blocks have the same
light, and as a 2 KiB nibble array otherwise. A uniform section expands on the first write of
a different value. Most sections are uniform (sky 15 above the terrain, sky 0 deep down, block
light 0 almost everywhere), so this removes about 80% of light memory. The same code can cover
the block metadata layer, which is all 0 in 85% of sections.

## Today

- `LevelChunk` holds three `DataLayer`s (`data` for meta, `skyLight`, `blockLight`), each a
  `public final byte[] data` of 16,384 bytes: two nibbles per byte, index `x << 11 | z << 7 | y`,
  the low nibble for even indices. Light is 32 KiB of the 80 KiB of arrays per chunk.
- **`DataLayer` itself** (vanilla): `get(x, y, z)`, `set(x, y, z, v)`, `isValid()` (`data != null`),
  `DataLayer(int)` (allocates `new byte[n >> 1]`) and `DataLayer(byte[])` (keeps the array).
  Everything below that doesn't touch `data` goes through these.
- **Vanilla code that touches `data` or builds layers** (from `javap -c` of the named jar):
  - `LevelChunk(Level, byte[], int, int)`: `new DataLayer(blocks.length)` for all three layers.
  - `LevelChunk.setBlocksAndData` (client, multiplayer `BlockRegionUpdatePacket` through
    `ClientPacketListener.handleBlockRegionUpdate`): `System.arraycopy` into `data.data`,
    `blockLight.data` and `skyLight.data` at offsets.
  - `LevelChunk.getBlocksAndData`: 12 reads of the three arrays. Only the
    `BlockRegionUpdatePacket` constructor calls it (through `Level.getBlocksAndData`), on a
    server; the client never does.
  - `OldChunkStorage.load`: `new DataLayer(tag.getByteArray(...))` for `Data`, `SkyLight` and
    `BlockLight`, `isValid()` on each, `new DataLayer(blocks.length)` for a missing one (then
    `recalcHeightmap` for missing sky light). Runs on the loader thread.
  - `OldChunkStorage.save`: puts `data.data`, `skyLight.data` and `blockLight.data` into the tag
    by reference.
  - `MultiplayerChunkCache.loadChunk`: `Arrays.fill(chunk.skyLight.data, (byte) -1)`.
  - Through `get`/`set` only: `getData`, `setData`, `getBrightness`, `setBrightness`,
    `getRawBrightness`, `setTile`, `setTileAndData`, `recalcHeightmap` (writes column sky light
    block by block), `recalcHeight`.
- **AC code that touches `data`:**
  - `MixinChunk`: `spreadSkyLightBeforeLoad` passes `skyLight.data` to `ChunkLight.sky` (on the
    generation worker, before the chunk is published); `ac$finishLight` passes both light
    arrays to `ChunkLight.finish`; `updateLightAcrossBorder` reads both chunks' arrays with
    `ChunkLight.getNibble`, 64-byte column runs at the border; `getDataColumn` copies a column
    run of any of the three layers with `NibbleBuffer.put(layer.data, ...)`. Meta writes call
    `this.data.set`.
  - `MixinChunkCache.chunkArrayBytes`: `data.length` of the three layers (the `W:` line).
  - `MixinGameOptions.updateWaterOpacity` (clear water option): `Arrays.fill(chunk.skyLight.data, 0)`
    on every loaded chunk, then vanilla `recalcHeightmap`.
  - `AsyncMcRegionChunkStorage.save` clones the tag's `Data`, `SkyLight` and `BlockLight` arrays
    (`LIVE_ARRAY_KEYS`, since `b6439046`), because `OldChunkStorage.save` put them in by
    reference.
  - `ChunkCensus` reads all three arrays.
  - `ChunkLight` writes through its own scratch: it unpacks into a byte per block, spreads, and
    `pack`s into the array it is given. `ChunkLightReference` and `ChunkLightBench` (temporary)
    only use their own arrays.
- **Threads:** light arrays are written on the generation worker before a chunk is in the
  cache, and on the main thread after. After that the only readers are on the main thread: the
  mesh copy (`LevelRegion.read`) and the save tag are both built there.

## Census

`scripts/chunkcensus.sh` with `-Dac.chunkcensus.radius=64` (`ChunkCensus`, `ddd7abf3`). Render
distance 124 (the dev option), flying along +x at 20 blocks/s, censuses over the loaded chunks
within 64 chunks. Light counts skip light-pending chunks (4–5%).

- **New world** (fresh Vanilla terrain): 4 runs of 5,300–9,500 chunks agree within a point.
  The last (9,526 chunks, after 3 min of flight and 1 min hovering):

  | section y | sky: uniform 0 | uniform 15 | ≤16 off | rest | block: uniform 0 | ≤16 off | rest |
  |---|---|---|---|---|---|---|---|
  | 0 (y 0–15) | 100% | 0% | 0% | 0% | 46.6% | 5.7% | 47.7% |
  | 1 | 100% | 0% | 0% | 0% | 69.9% | 7.6% | 22.5% |
  | 2 | 99.7% | 0% | 0.1% | 0.2% | 87.1% | 4.0% | 8.9% |
  | 3 (y 48–63) | 43.0% | 0% | 5.0% | 52.0% | 95.0% | 1.6% | 3.3% |
  | 4 | 3.0% | 25.0% | 3.7% | 68.2% | 99.2% | 0.2% | 0.6% |
  | 5 | 0.5% | 66.9% | 4.9% | 27.7% | 99.7% | 0.1% | 0.2% |
  | 6 | 0.2% | 93.0% | 1.0% | 5.8% | 99.9% | 0% | 0% |
  | 7 (y 112–127) | 0% | 98.0% | 0.2% | 1.7% | 100% | 0% | 0% |
  | all | 43.3% | 35.4% | 1.9% | 19.4% | 87.2% | 2.4% | 10.4% |

  No section was uniform at any other value. Bytes per chunk, payload plus 16 per array
  header: sky 16,384 today, 3,525 uniform-or-full, 3,223 with up to 16 patched values, 2,758
  as a 1/2/4-bit palette; block light 16,384, 2,122, 1,732, 1,779. Meta: all 0 in 85.2% of
  sections.
- **World 1** (an AC-made map with Vanilla terrain): sky uniform 79.1%, block 86.8%,
  uniform-or-full 3,459 + 2,180 bytes per chunk, meta all 0 in 84.5%. The same as a new world.
- No map in `maps/` has an AC adventure map's custom blocks or light bulbs; see open question 4.

**What it saves at render distance 64** (129² = 16,641 chunks): light is 520 MiB today and
about 91 MiB as uniform-or-full sections (5,647 bytes per chunk plus about 100 for the section
tables), so **about 430 MiB less**. Meta in the same storage goes from 260 MiB to about 40 MiB.
Together the chunk arrays go from about 1,300 MiB to about 650 MiB. At the dev render distance
of 124 (62,001 chunks) light alone is 1.9 GiB today.

Patching a few differing values, or palettes of 1–2 bits, would save another 2–5% of light
bytes. That isn't worth their code.

**Time:** in the same flight under JFR (1 ms sampling), `LevelRegion.read` is 15.5% of
main-thread samples, but 78.5% of that is `Level.getChunk` (line 120), which generates and
decorates chunks on the spot. The four copies are about 19% of it: ids 6.0%, meta 4.4%, block
light 4.4%, sky light 2.6%. So the light copies are about 1.1% of main-thread time, and filling
uniform sections instead can't save more than that. `DataLayer.get` is 0.7% of main-thread
samples (`LevelChunk.getBrightness` from `LightUpdate` and entity brightness).

## Why

- **Memory.** The numbers above. Per line of code, this is the largest memory cut in the chunk
  plans, larger than block palettes for ids.
- **Cheaper copies and sharing.** A uniform section is one value: the mesh copy repeats it, a
  save writes it out with `Arrays.fill`, and a snapshot shares it without copying.
- **Not for speed.** The light copy in `LevelRegion.read` is about 1% of the main thread.

## Design

- **State lives in `DataLayer`, through a mixin** (`MixinDataLayer`, `ExDataLayer`), not in a
  new section type. Every `get`/`set` caller then keeps working unchanged, the three
  `LevelChunk` fields keep their type, and nothing waits for the palette plan's `ChunkSection`.
  A subclass would also work, but then `get`/`set` call sites would see two classes (meta stays
  a plain `DataLayer` unless open question 1 says otherwise). One class keeps them monomorphic.
- **Fields:** `@Unique byte[][] ac$sections` (8 entries, `null` = uniform) and
  `@Unique int ac$uniform` (the 8 uniform values as nibbles, section `s` at bits `4s`). `data`
  becomes `@Mutable` and is `null` after construction, so a reader the accessors missed fails
  at once.
- **In-section order:** `x << 8 | z << 4 | (y & 15)`, two per byte, low nibble first. A column
  in a section is 8 consecutive bytes, as in the palette plan's sections. An expanded section
  is 2,048 bytes.
- **Reads:** `get` becomes:
  ```java
  int s = y >> 4;
  byte[] section = this.ac$sections[s];
  if (section == null) {
      return (this.ac$uniform >>> (s << 2)) & 15;
  }
  int i = x << 8 | z << 4 | (y & 15);
  return (section[i >> 1] >> ((i & 1) << 2)) & 15;
  ```
  That is one more load and a branch, which should be well predicted within a region of the
  world. Today `get` with y = 128 reads the next column's y 0; with sections it throws (open
  question 3).
- **Writes:** `set` on a uniform section with the same value does nothing. With another value
  it allocates the section filled with the old value (`Arrays.fill(section, (byte) (v * 0x11))`),
  then writes. Sections never shrink during play.
- **Compression points:** wherever a whole layer is written at once, through
  `ac$setFlat(byte[])`, which checks each section while copying (a section is uniform when its
  2,048 bytes all equal `v * 0x11`):
  - generation: `ChunkLight.sky` on the worker (sky); block light starts uniform 0 and is never
    allocated;
  - `ac$finishLight` (both layers; `ChunkLight.block` with no emitter is all 0, so that layer
    stays uniform without a scan);
  - load: the `DataLayer(byte[])` constructor tail compresses the array from the tag;
  - the clear-water relight (`ac$fill(0)`, then `recalcHeightmap` expands what it writes).

  Nothing recompresses during play: a section that becomes uniform again through edits stays
  expanded until the chunk is relit, unloaded or reloaded. Recompressing on save would be cheap
  (the save already copies the layer out), but light changes don't mark chunks unsaved, so it
  would rarely run. Skip it unless the `W:` line drifts up while playing in one place.
- **Accessors** (`ExDataLayer`, implemented on the flat array in step 1, on sections in step 2):
  - `ac$copyFlat(byte[] dst)` and `ac$setFlat(byte[] src)`: today's 16,384-byte layout, for
    `ChunkLight`, saving, loading and the census.
  - `ac$fill(int value)`.
  - `ac$copyColumn(int x, int z, int y0, int n, NibbleBuffer dst)`: for `getDataColumn`. Per
    section, a uniform run is `dst.repeat(v, k)` and an expanded one is a `put` of `k` nibbles.
  - `ac$copyColumnBytes(int x, int z, byte[] dst)`: one column's 64 bytes, for the border step,
    which keeps its byte-wise comparison.
  - `ac$bytes()`: the memory held, for `chunkArrayBytes` and the census.
  - `ac$isUniform(int s)` and `ac$uniformValue(int s)`: for step 3 and the census.
- **Building layers without the 16 KiB:** `@Redirect` the `NEW DataLayer(I)` in
  `LevelChunk.<init>(Level, byte[], int, int)` and in `OldChunkStorage.load` to a factory. The
  factory calls `new DataLayer(EMPTY)` (a shared zero-length array) and marks every section
  uniform 0. A `DataLayer(int)` built anywhere else still works: its tail injection drops the
  array.
- **Hot path cost.** `DataLayer.get` is 0.7% of main-thread samples in a flight, so even a 30%
  slower `get` would cost about 0.2% of the main thread (a guess). Measure it two ways, before
  and after step 2:
  - a timed sweep of `LevelChunk.getBrightness` over every block of the loaded chunks, added to
    `/chunkcensus` as a line (ns per call, best of 3);
  - JFR's main-thread share of `DataLayer.get`, `LightUpdate.update` and
    `Level.getRawBrightness` in the same flight.

## Plan

1. **Accessors, flat arrays kept.** *(~110 lines, one commit; plus ~20 for the census sweep in
   its own commit.)* Add `ExDataLayer` and `MixinDataLayer` with the accessors on today's
   array, and route every user listed in Today through them:
   - `MixinChunk`: `ChunkLight.sky` and `ChunkLight.finish` write into per-thread 16 KiB
     scratch arrays, then `ac$setFlat`. `updateLightAcrossBorder` reads two
     `ac$copyColumnBytes` copies per column. `getDataColumn` calls `ac$copyColumn`.
     `ChunkLight`'s signatures don't change. These lines are where the light work happens;
     coordinate with whoever is changing `ChunkLight` at the time.
   - `chunkArrayBytes` → `ac$bytes`; `updateWaterOpacity` → `ac$fill(0)`; `ChunkCensus` →
     `ac$copyFlat` into a scratch.
   - `OldChunkStorage.save`: `@Redirect` the three `DataLayer.data` reads to fresh arrays from
     `ac$copyFlat`, and drop `Data`, `SkyLight` and `BlockLight` from `LIVE_ARRAY_KEYS`, since
     they are no longer the chunk's own arrays.
   - `MultiplayerChunkCache.loadChunk` → `ac$fill(15)`. `@Overwrite setBlocksAndData` and
     `getBlocksAndData` to go through `ac$copyFlat`/`ac$setFlat` of a scratch, or per nibble
     (~40 lines; open question 2).
   - **Check:** `grep -rn "\.data\b" src/main` shows no `DataLayer.data` outside
     `MixinDataLayer`. The light bench reports 0 mismatches. `/chunkcensus` on a saved world,
     without flying, gives the same light rows as before. After saving, quitting and reloading
     a world, the light looks the same.
2. **Sections behind the accessors.** *(~150 lines, one commit.)* The fields, `get`, `set`,
   `isValid` and the accessors from Design, all on sections; `data` set to `null`; the
   constructor redirects. `getDataColumn` now repeats uniform runs, which covers most of what
   step 3 could add.
   - **Check:**
     - The light bench reports 0 mismatches (it compares `ChunkLight`'s output, which now goes
       through `ac$setFlat`).
     - `/chunkcensus` light rows are unchanged against step 1 on the same saved world.
     - `W:` bytes and heap after GC (`jdk.GCHeapSummary`) in the step 1 flight match the
       census estimate.
     - The census sweep and the JFR shares from Design's hot-path item.
   - **Scenes:**
     - a torch placed and removed in a cave (sections expand);
     - water and lava next to light;
     - the clear water option on and off;
     - TNT in a lit cave;
     - save, quit, reload;
     - the Nether (no sky; sky stays uniform 0);
     - an AC map with light bulbs and triggers (open question 4).
3. **`LevelRegion.read` fills uniform slices.** *(~30 lines, one commit; only if step 2's JFR
   still shows the light lines above 0.5% of the main thread.)* In the slice consumer, ask each
   section the slice crosses once whether it is uniform. For uniform ones, fill every column of
   the slice with `repeat` instead of calling `getDataColumn` per column. Check:
   - The meshes look the same. Meshes are cached by `lightHash`; fly a new world and look at
     caves and overhangs.
   - JFR line split of `LevelRegion.lambda$read$0` before and after.

## Things to keep working

- Saves keep their format: `Data`, `SkyLight` and `BlockLight` are written flat, and loading
  compresses them.
- `lightHash`: light changes still bump it and don't mark chunks unsaved.
- `ac$finishLight`, the light-pending state, the border step and the light bench.
- `EmptyLevelChunk`: its layers come from the same constructor and stay uniform 0.
- Chunks generated on the worker: `ChunkLight.sky`'s scratch is per thread, and `ac$setFlat`
  runs before the chunk is published.
- AC blocks with positional light (light bulbs, trigger and redstone-power blocks) and the
  clear water option.
- Multiplayer chunk data, if open question 2 says it stays.

## Fits with the other plans

- [Palette-compressed chunks](../world/palette-compressed-chunks.md): this plan answers its
  open question 6. If meta uses this storage (open question 1), meta gets that plan's layout A
  at section granularity, and only ids are left for that plan. Its `ac$copyData` becomes
  `ac$copyFlat` on the meta layer. Both plans use the same in-section order, so a later
  `ChunkSection` can hold this plan's section arrays directly.
- [Copy-on-write chunk arrays](../world/copy-on-write-chunk-arrays.md): a uniform section never
  changes in place, so it needs no flag. An expanded section is a 2 KiB array, so the shared
  flag goes per section, and the first write after a snapshot copies 2 KiB instead of 16 KiB.
  That plan's "whole-chunk copies" risk then mostly goes away. Do this plan first.
- [Breadth-first light engine](breadth-first-light-engine.md) step 5 (light readable while
  written): its per-section arrays are these sections. The published copy is a second
  `byte[][]`, which shares the uniform sections at no cost.
- [Final relight](final-relight-off-main-thread.md) plan B computes into fresh arrays and
  copies them in on the main thread. That copy is `ac$setFlat`, which compresses.

## Check

- The census rows stay unchanged through every step.
- `W:` bytes and heap after GC drop by roughly the census estimate: about 430 MiB of light at
  render distance 64, and 220 MiB more with meta.
- Main-thread shares of `DataLayer.get`, `LightUpdate.update` and `LevelRegion.read` stay
  within noise.
- The light bench stays at 0 mismatches.

## Open questions (with recommendations)

1. **Meta too?** The same mixin covers the meta layer, which is all 0 in 85% of sections
   (about 220 MiB at render distance 64). Meta writes are frequent (fluids, redstone, crops),
   but a section expands only once. Recommendation: yes, since it needs no extra code. Leave
   meta out only if the palette plan is about to replace meta storage.
2. **Multiplayer** (`setBlocksAndData`, `MultiplayerChunkCache`): keep it working (~40 lines in
   step 1) or declare it unsupported? This is the same question as the palette plan's open
   question 3. Recommendation: keep it.
3. **y outside 0–127 in `get`/`set`:** today y = 128 reads the next column's y 0. Should
   sections throw there and the callers that show up in the step 2 scenes get fixed, or mask y
   and return 0 above? Recommendation: throw in step 2, see what breaks, then decide.
4. **Test map:** which AC adventure map with light bulbs, triggers and custom blocks should the
   census and the step 2 scenes use? None in `maps/` has them.

## Recommendation

Worth doing, for memory. It saves about 430 MiB at render distance 64 (light 520 → 91 MiB), or
650 MiB in all with meta, for about 260 lines in steps 1 and 2. It does not make the main thread
faster: the light copy it shortens is about 1% of the main thread. Step 3 waits for a
measurement.
