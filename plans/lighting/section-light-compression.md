# Section light compression

Store each 16×16×16 section of a chunk's light as one value when all its blocks have the same
light, and as a 2 KiB nibble array otherwise. A uniform section expands on the first write of
a different value. Most sections are uniform (sky 15 above the terrain, sky 0 deep down, block
light 0 almost everywhere), so this removes about 80% of light memory. The same code can cover
the block metadata layer, which is all 0 in 85% of sections.

## Status

Steps 1, 2, 2b (meta) and 3 are done (census checks, accessors, light in sections, meta in
sections, mesh copy). Memory came out as the census predicted: chunk arrays went from 82,176 to
40,909 bytes per chunk, and the heap after a full GC from 1,228 to 698 MiB at 13,616 loaded
chunks. Light reads (`DataLayer.get`) cost the same.

The census (`ChunkCensus`, `/chunkcensus`, `scripts/chunkcensus.sh`) and the light bench
(`/lightbench`) behind the numbers below are temporary tools that are not part of these PRs.

The mesh copy got slower with sections (2.3% → 13.0% of the main thread in a flight, details
under step 2), which the plan did not expect. Step 3 made it as cheap as with flat arrays again
(2.4%). "Today" below describes the code before step 1.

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
    (`LIVE_ARRAY_KEYS`), because `OldChunkStorage.save` put them in by
    reference.
  - `ChunkCensus` reads all three arrays.
  - `ChunkLight` writes through its own scratch: it unpacks into a byte per block, spreads, and
    `pack`s into the array it is given. `ChunkLightReference` and `ChunkLightBench` (temporary)
    only use their own arrays.
- **Threads:** light arrays are written on the generation worker before a chunk is in the
  cache, and on the main thread after. After that the only readers are on the main thread: the
  mesh copy (`LevelRegion.read`) and the save tag are both built there.

## Census

`scripts/chunkcensus.sh` with `-Dac.chunkcensus.radius=64` (`ChunkCensus`). Render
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
  - `ac$isUniform(int s)` and `ac$uniformValue(int s)`: for step 3 and the census. Not added
    yet; nothing needed them.
- **Building layers without the 16 KiB:** `@Redirect` the `NEW DataLayer(I)` in
  `LevelChunk.<init>(Level, byte[], int, int)` to `ExDataLayer.createEmpty()`, which calls
  `new DataLayer(NO_DATA)` (a shared zero-length array) and marks every section uniform 0. The
  ones in `OldChunkStorage.load` never run (`isValid` was always true there, since
  `getByteArray` never returns null) and are not redirected. A `DataLayer(int)` built anywhere
  else still works: its tail injection drops the array.
- **Hot path cost.** `DataLayer.get` is 0.7% of main-thread samples in a flight, so even a 30%
  slower `get` would cost about 0.2% of the main thread (a guess). Measure it two ways, before
  and after step 2:
  - a timed sweep of `LevelChunk.getBrightness` over every block of the loaded chunks, added to
    `/chunkcensus` as a line (ns per call, best of 3);
  - JFR's main-thread share of `DataLayer.get`, `LightUpdate.update` and
    `Level.getRawBrightness` in the same flight.

## Plan

Measurements below use `scripts/chunkcensus.sh` with `-Dac.chunkcensus.radius=64`:

- **No-flight runs** open a copy of a saved world (the census saves of a new world and of World
  1) with `-Dac.chunkcensus.flyTicks=0 -Dac.chunkcensus.runs=2 -Dac.chunkcensus.roundTrip=true`
  and compare the second census (13.5k chunks, the same count in every build).
- **Flights** fly 2 min along +x from the same copy of the new-world save
  (`-Dac.chunkcensus.flyTicks=2400 -Dac.chunkcensus.everyTicks=2400 -Dac.chunkcensus.runs=1`)
  under JFR with 1 ms sampling; shares are of main-thread samples from 20 to 120 s
  (`java scripts/JfrProfile.java --from=20 --to=120 <jfr> main`), which leaves out world load
  and the census at the end. About 18k main samples each.

0. **Done: census checks.** The census also logs the loaded chunks' array bytes
   per chunk (the `W:` count) and the heap after a full GC, times `LevelChunk.getBrightness`
   over every block (both layers, best of 3), and with `ac.chunkcensus.roundTrip` saves each
   censused chunk to NBT bytes through `OldChunkStorage.save`, loads it back through
   `OldChunkStorage.load` and compares meta and light block by block.
1. **Done: accessors, flat arrays kept.** As planned, with these differences:
   - `ChunkLight.flatScratch()` holds the two per-thread flat arrays. A static field in
     `MixinChunk` broke the game: with a static initializer in the mixin, Mixin stopped merging
     `MixinChunk`'s instance field initializers into `LevelChunk`'s constructor, so
     `worldGenLight` was null and the first chunk load threw. Keep static fields out of mixins
     that have instance field initializers.
   - `MultiplayerChunkCache.loadChunk` is a `@Redirect` of its `Arrays.fill` in a new client
     mixin. `setBlocksAndData` is overwritten (copy out, patch, `ac$setFlat`).
     `getBlocksAndData` is server-only, stripped on the client, and not covered.
   - **Checks:** no `DataLayer.data` user is left outside `MixinDataLayer` (the redirect in
     `MixinWorldManager` names the field). `/lightbench` 0 mismatching. No-flight census rows,
     both maps, the same as before; sky and block bytes per chunk within 1. Round trip 0
     mismatching of 13.5k chunks on both maps.
2. **Done: light in sections.** `NibbleSections` (a plain class) does the
   flat-to-section conversions, one `long` per column of a section; `MixinDataLayer` holds
   `byte[][] sections` and `int uniform`. Meta stayed fully expanded in this commit, to measure
   light alone. `isValid` returns true. A layer built from a byte array of the wrong length
   throws (vanilla failed later, at the first read).
   - **Checks:** `/lightbench`, now passing `ChunkLight`'s output through a layer and back, 0
     mismatching. No-flight census light rows unchanged on both maps; round trip 0 mismatching.
   - **Memory:** chunk arrays 82,176 → 54,857 bytes per chunk: light 32,768 → 5,449, against
     the census estimate of 5,589 (which counts array headers). Heap after a full GC 1,228 →
     874 MiB at 13,616 loaded chunks; World 1 1,235 → 884 MiB.
   - **Time, light reads:** in the flights, `DataLayer.get` 0.4 → 0.3% of main,
     `Level.getBrightness` 1.3 → 1.3%, `LightUpdate.update` 3.2 → 3.3%, `ac$finishLight` 1.2 →
     1.4%. The census sweep varies between JVM runs more than between builds: 0.58 and 0.64 ns
     per call before, 0.75 after on the new world; 1.18 before and 1.19 after on World 1; 0.59
     and 1.89 in the two flights.
   - **Time, mesh copy: slower.** `LevelChunk.getDataColumn` 2.3 → 10.8% of main
     (`LevelRegion.read` 19.6 → 27.8%). A mesh region is 20³ (a 2-block margin), so it reads 20
     heights per column, from 16k − 2 to 16k + 18, which cross three sections (2, 16 and 2
     values): each column of each layer is three `NibbleBuffer` `put` or `repeat` calls instead
     of one. The reads start at an even height into an even buffer index, so the flat copy was
     one `System.arraycopy` of 10 bytes per column; the extra cost is the calls, and
     `ac$copyColumn` itself is 45% self time. The design's assumption that repeating uniform runs
     would make this cheaper was wrong.
2b. **Done: meta in sections** (the user's decision): no forced expansion.
   - **Checks:** no-flight census meta rows unchanged on both maps; round trip 0 mismatching.
   - **Memory:** 54,857 → 40,909 bytes per chunk (meta 16,384 → 2,436; the census predicted
     2,441); heap after a full GC 874 → 698 MiB (World 1 884 → 696 MiB).
   - **Expansions** (a temporary counter on the three meta writes in `MixinChunk`, in a flight):
     40.1M meta writes during decoration expanded 19,453 uniform sections (1 in 2,061); 159k
     writes outside decoration expanded 92. Most writes put 0 into an all-0 section.
   - **Time:** `LevelChunk.getData` 0.0 → 0.1%, `DataLayer.get` 0.3 → 0.4%. `getDataColumn`
     10.8 → 13.0%, now mostly `NibbleBuffer.repeat` (2.2 → 4.8%) for the uniform meta runs.
3. **Done: the mesh copy is as cheap as with flat arrays again.** Two commits, "Copy mesh light
   and meta section by section" and "Write the mesh copy's section runs as whole bytes". Shares
   of main-thread samples (20 to 120 s) in the flight described above, each build flown once:

   | build | light and meta copy | `LevelRegion.read` |
   |---|---|---|
   | flat arrays (before step 2) | 2.3% | 19.6% |
   | sections, per column (step 2b) | 12.9% | 28.7% |
   | per section, `repeat`/`put` per column (first commit) | 7.2% | 24.5% |
   | per section, whole bytes (second commit) | 2.4% | 18.2% |

   The copy is `getDataColumn` in the first two rows and `LevelRegion.readLayer` in the others.
   The flat-array row is from the flights of step 2; the others were flown for this step. The
   last build also has "Skip vanilla's column sky light for chunks not loaded yet" (generation
   sky light, on the worker thread).
   `LevelRegion.read` is mostly `Level.getChunk` (generation and decoration on the spot), which
   varies between flights by a few points.
   - **Where the time went** (by line, step 2b): in `ac$copyColumn`, 59% self, 33% in
     `HeapNibbleBuffer.repeat` (uniform runs: most sections are uniform) and 7.5% in `put`. With
     the region read from 16k − 2, every run starts and ends on a byte, so `put`'s nibble-by-nibble
     path never ran. It was the number of runs: three per column and layer instead of one, each a
     call with its own section lookup, buffer position checks and an `Arrays.fill` or
     `System.arraycopy` of 1 or 8 bytes. After the first fix each run cost about as much as a
     whole flat column did.
   - **Per section.** `LevelRegion.read` copies each layer of a chunk slice through
     `ExDataLayer.ac$copyColumns`, which looks each section up once and then fills or copies
     every column's part of it; heights outside 0–127 are filled per column in `readLayer`.
   - **Whole bytes.** Where every run is whole bytes of the buffer (always, for the
     mesh copy), `NibbleSections.copyColumns` writes into the buffer's array directly: a uniform
     run is one byte or one `long` of its value, an expanded one a byte or a `long` copied from the
     section's column. Other alignments keep the `NibbleBuffer` path.
   - **Not kept:** a short-run path in `HeapNibbleBuffer.repeat` (a byte loop instead of
     `Arrays.fill`, without `position()`), tried after the per-section commit: 7.2 → 7.7%, no gain.
   - **Not needed:** reading meshes from an aligned height. The reads are already byte-aligned,
     and 20 heights cross three sections from any start.
   - **Checks:** a temporary check read every region a second time and compared each block id,
     meta and light value with `DataLayer.get` on its chunk (0 below the world, sky 15 above):
     0 mismatching in about 155k regions (1.2 billion values) after each commit, in a 1 min
     flight. It has to read twice: `Level.getChunk` during a read can generate and decorate a
     chunk, and decoration writes into neighbours whose columns that read already copied, so a
     region can hold slightly stale blocks and light (as before this plan; a guess, not checked:
     those writes mark the section dirty, so its next rebuild picks them up). After
     the whole-bytes commit: no-flight census round trip 0 mismatching of 13,546 chunks (both
     censuses), `/lightbench` 0 mismatching in 3 runs.
   - **Found on the way, fixed:** with the debug screen open, the `W:` line's
     `chunkArrayBytes` walked every loaded chunk's sections four times a second (it read
     `data.length` before step 2): 3.0% of main in the step 2b flight. Each layer now counts its
     expanded sections where they change; the line is 0.1% of main. A temporary check compared
     the count with a walk 6.3M times over a flight: no difference. The debug screen was open in
     the step 2b flight and closed in the per-section and whole-bytes flights, so the step 2b row
     above carries those 3.0% more main-thread samples than the others.
   - **Left over:** `AC_LevelSource.getDataColumn` (in `LevelChunk`, `Level` and `LevelRegion`)
     and `ExDataLayer.ac$copyColumn` have no caller now; they could go.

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
- Multiplayer chunk data (`setBlocksAndData`, `MultiplayerChunkCache.loadChunk`).

## Scenes to look at in the game

Not yet looked at by a person; the checks above are arrays and logs only. On a new world and on
a real AC adventure map with light bulbs, triggers and custom blocks:

- a torch placed and removed in a cave (sections expand), and in open air;
- water and lava next to light; flowing water and lava (meta writes);
- the clear water option on and off (sky light is refilled and recomputed);
- TNT in a lit cave;
- redstone, doors, crops and other blocks whose meta changes;
- light bulbs and trigger-powered light switching on and off;
- save, quit, reload, and look at the same place;
- the Nether (no sky; sky stays uniform 0);
- a multiplayer server, if one is at hand (`setBlocksAndData`).

## Fits with the other plans

- [Palette-compressed chunks](../world/palette-compressed-chunks.md): this plan answers its
  open question 6. Meta now uses this storage, which is that plan's layout A at section
  granularity, so only ids are left for that plan. Its `ac$copyData` is `ac$copyFlat` on the
  meta layer. Both plans use the same in-section order, so a later `ChunkSection` can hold this
  plan's section arrays directly.
- [Copy-on-write chunk arrays](../world/copy-on-write-chunk-arrays.md): a uniform section never
  changes in place, so it needs no flag. An expanded section is a 2 KiB array, so the shared
  flag goes per section, and the first write after a snapshot copies 2 KiB instead of 16 KiB.
  That plan's "whole-chunk copies" risk then mostly goes away.
- [Breadth-first light engine](breadth-first-light-engine.md) step 5 (light readable while
  written): its per-section arrays are these sections. The published copy is a second
  `byte[][]`, which shares the uniform sections at no cost.
- [Final relight](final-relight-off-main-thread.md) plan B computes into fresh arrays and
  copies them in on the main thread. That copy is `ac$setFlat`, which compresses.

## Answered questions

1. **Meta too?** Yes (the user's decision); done in step 2b.
2. **Multiplayer:** kept working through the accessors (`setBlocksAndData`,
   `MultiplayerChunkCache.loadChunk`). Not tested against a server.
3. **y outside 0–127:** a temporary probe in `get` and `set` (step 1) counted calls with x, y or
   z out of range in flights over a new world and World 1, in the light bench's flight and in
   the no-flight censuses: none. So sections throw for y outside 0–127 (the `sections` array
   bound). x and z out of range are not checked in a uniform section (an expanded one throws
   for most of them); the probe found no such caller either.
4. **Test map:** none with light bulbs and triggers is available; the checks used a new world
   and World 1. The scenes above are for a real AC map.

## Possible follow-ups

- **Done: recompress after the clear water toggle** (since removed; see below). The clear water
  steps in this list landed as one commit, "Relight every loaded chunk with ChunkLight when
  clear water is toggled". The toggle's relight is not
  done in one call: `recalcHeightmap` writes each column's sky light at once, through `set`, and
  `lightGap` queues light updates for the spread, which `Level.updateLights` works through over
  the next frames. So the toggle hands its chunks to the level, and `updateLights` does an
  `ac$copyFlat`/`ac$setFlat` round trip on each once it finds the queue empty. Before it, the
  toggle relit only chunk coordinates -512 to 511 (now every loaded chunk). The
  census can toggle clear water between runs (`-Dac.chunkcensus.toggleClearWater=true`).
  - **Checks**, no-flight censuses on a copy of the new-world save, toggling on after the first
    and off after the second (1 min apart): the round trip has 0 mismatching in all three, and
    after toggling off no chunk's sky light holds more memory than a fresh load of it (without
    the recompress, 12,385 of 13,546 do).
  - **Memory:** 40,903 → 40,911 → 40,863 bytes per chunk (before, on, off); without the
    recompress 40,898 → 45,947 → 46,228. The recompress takes 50–68 ms on the main thread for
    12–14k chunks, once per toggle, and takes the relit chunks' sky light from about 9,200 to
    3,400 bytes per chunk.
  - **Finding, fixed:** the toggle's relight (vanilla's column walk and light gaps)
    didn't give a fresh load's light: after toggling on and off, 7,060 of 13,050 chunks had other
    sky light than before (6,866 of 12,404 without the recompress, so not the storage), sky light
    stayed below `ChunkLight.finish` in 2.7M blocks of 6,374 chunks, and block light through
    water was never relit. The toggle now relights both layers of each loaded chunk as
    `ac$finishLight` does (`ac$relight`), then queues the light across each border between them
    once. A chunk whose light is pending gets the new opacity when it finishes; a neighbour that
    isn't loaded crosses the border when it loads, as it would anyway.
    In multiplayer the loaded chunks come from the cache's map (`ExLoadedChunks`), since
    `MultiplayerChunkCache.hasChunk` is always true and `getChunk` falls back to the empty chunk.
    Not tried against a server.
    - **Checks**, the same no-flight censuses, comparing each chunk's light with the first
      census (only chunks censused there). Without a toggle, 32 chunks' sky light and 36 chunks'
      block light change in 2 min by themselves. After toggling on and off, 426 of 11,123 chunks
      differ in sky light and 29 in block light. After a second on and off, the light equals the
      first relight's in all but 29 (sky) and 7 (block) of 13,084 chunks, the same as without a
      toggle. So the relight is reproducible, and the 426 come from how the saved light was made.
      Within 16 chunks of the player, 440 of the 446 differing blocks are below
      `ChunkLight.finish` before or after; every block below it (12k in the interior) equals the
      light update rule (brightest neighbour less the block's opacity). The column walk keeps 15
      less the opacities above all the way down a column, also through air under an overhang;
      a light update that passes such a block lowers it, and which ones get passed depends on
      which light updates ran since the chunk was lit. With clear water on, light is the same
      as `ChunkLight.finish` in 7,781 (sky) and 9,638 (block) of 13.2k chunks; elsewhere it is
      raised by light from neighbouring chunks, or lowered by light updates in that way, in the
      same proportions as before the toggle. `/lightbench` 0 mismatching.
    - **Time** on the main thread, at 11.6k and 13.2k loaded chunks: toggling on 627 ms at once
      and 2,059 ms of light updates over 623 frames (945k queued) before, 494–512 ms and
      315–325 ms over 82 frames (11k queued) now; toggling off 597 + 184 ms before (it left sky
      light too dark), 555–574 + 357 ms now.
    - **The recompress is now nearly a no-op**: the relit layers come compressed from
      `ac$setFlat`, and the light updates across borders take sky light from 3,435 to 3,434
      bytes per chunk. It cost 19–30 ms per toggle and was removed again.
- **Done: skip vanilla's column walk during generation.** A `@Redirect` of
  `recalcHeightmap`'s `hasCeiling` read skips it while the chunk is not loaded;
  `spreadSkyLightBeforeLoad` replaces the whole layer right after, and `ChunkLight.sky` never
  reads the layer.
  - **Checks:** a temporary check replayed the old path (walk, then `ac$setFlat`) on a copy of
    each generated chunk's layer in a 1 min flight: 0 of 12,000 chunks differ, in values or in
    which sections are expanded. `/lightbench` 0 mismatching.
  - **Saving**, per generated chunk on the worker, after warm-up: the walk took 27–31 µs;
    `ac$setFlat` costs the same either way (about 1 µs). The walk expanded 4.5 sections, of which
    1.5 stay expanded, so about 6 KiB less garbage per chunk.

## Recommendation

Keep it for memory: 82,176 → 40,909 bytes of chunk arrays per chunk, 530 MiB less heap at 13.6k
loaded chunks, with the same light and meta (census rows, round trips, bench). Since step 3 the
mesh copy costs the same as with flat arrays (2.4% against 2.3% of the main thread in a flight).
