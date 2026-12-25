# Unload chunks that leave the load distance

The world chunk cache (`W:` on the debug screen) keeps chunks far behind the player loaded
until something else happens to need their slot. Unload them once they leave the load
distance, like modern Minecraft does.

## Symptom

At render distance 64 (2026-12-16/17 screenshots): `W: 18694/65536` to `W: 22701/65536`
loaded, 1.5–1.8 GB of chunk arrays. A square of the load distance needs about 17.7k chunks
(a circle about 13.7k). At render distance 124 ([async-world-generation.md](async-world-generation.md))
live heap climbed to
5.3 GiB, almost all chunk arrays (80 KiB each), and maximum render distance can't fit the
default 6 GiB heap at all.

## Cause (verified in code)

- `MixinChunkCache` stores chunks in a wrap-around array `chunksWide` × `chunksWide`, indexed
  by `x & mask`, `z & mask`. `resize()` makes it the next power of two of
  `2 × ofChunkLoadDistance()` (load distance = max(render, simulation + preload) + border), so
  at render distance 64 it is 256 wide: about twice the width that is needed.
- A chunk leaves the cache only in `putChunk`, when a different chunk lands in the same slot
  (`prevChunk.unload()`, `saveChunk`, `saveEntities`). Nothing else ever unloads. Moving away
  from a chunk doesn't free it until you've moved about 256 chunks along an axis.
- `fits()` (vanilla's `±15` around `centerOn`, patched to `±mask`) accepts chunks up to 255
  chunks from the centre, so far chunks also pass every `hasChunk`/`getChunk` check.
- `loadQueue` tickets are never cancelled. The HUD showed `R: 357` ready tickets (27 MB) that
  `getChunk` never took.

Related bugs found on the way:

- `resize()` drops chunks that no longer fit from the array without `unload()`, so their
  entities and tile entities stay registered in the level.
- `putChunk` evicts `prevChunk` without clearing `last`/`xLast`/`zLast`. If they point at the
  evicted chunk, `hasChunk`/`getChunk` keep returning it.
- Guess, to check: entities in far chunks keep ticking, because `Level.tick(Entity)` only
  asks whether chunks around them exist.

## Plan, cheapest first

1. **Count first.** Extend the `W:` line with chunks outside the load distance (or log it
   with the stats refresh). This gives the number to beat, and shows that step 2 works.
   *Done:* `X:` on the `W:` line counts loaded chunks further than the load distance from the
   cache's centre along either axis. After flying around (2026-12-19):
   `W: 39602/65536, X: 36535, Q: 2229, R: 2229, 3278MB`, so 92% of loaded chunks were
   beyond the load distance, and every queued ticket held a chunk nobody took.
2. **Unload sweep.** Each frame, walk a slice of the slots with a cursor (budgeted, for
   example a few hundred slots or 0.5 ms). Unload a chunk that is further than the load
   distance plus a margin (2 chunks of hysteresis, so chunks don't flicker at the edge):
   `unload()`, `saveChunk` (async through `AsyncMcRegionChunkStorage`), `saveEntities`,
   null the slot, and clear `last` if it points at the chunk. Never the player's chunk; the
   load distance already exceeds the render distance, so nothing visible goes.
   *Done:* `sweepFarChunks` runs at the start of `ChunkCache.tick()`, looks at 4096 slots
   per tick and evicts at most 256, beyond load distance + 2. `putChunk` and the sweep share
   `evict`, which also clears `last` (the second related bug below). The sweep skips a chunk
   that was loaded or fetched with `getChunk` less than 10 s (200 cache ticks) ago (stamped
   when `getChunk` switches chunks, not in `hasChunk`), so a chunk that something far from the
   player keeps reading (a cutscene camera, entities there) isn't evicted and reloaded every
   tick. While a cutscene camera is active, `MixinMinecraft.tick` also gives the cache a
   keep centre at the camera's chunk, and the sweep leaves chunks within the same distance of
   it alone. Queued tickets are still discarded at once. After flying around
   (2026-12-19): `W: 16507/65536, X: 0, Q: 1187, R: 1187, 1386MB`; `W:` is now about the
   load-distance square.
3. **Cancel tickets outside the radius.** Drop `loadQueue` entries further than the margin.
   A generated chunk already done can be saved instead of thrown away. This overlaps with
   steps 3 and 6 of [async-world-generation.md](async-world-generation.md); do it once.
   *Done:* the same tick sweep drops queued tickets beyond load distance + 2 and calls
   `ChunkTicket.discard`, which logs a load that failed or fails later (nothing will
   `get()` it). `MappedChunkTicket` replaces `SupplierChunkTicket`, so a discarded lazy
   ticket still reaches its storage load. Done chunks are thrown away, not saved; they
   regenerate the same. After flying at render distance 80 (2026-12-19):
   `W: 7921/65536, X: 55, Q: 138, R: 138, 631MB`. `X:` is the 2-chunk margin. The 138
   tickets left are inside the load distance and never taken: `updateDirtyChunks` requests
   one bounding box around up to 256 render sections (its TODO). Requesting per section
   would remove them, about 11 MB here. *Done:* each section now requests its own 3×3
   chunks; `Q:` and `R:` stay at 0 while flying (2026-12-19).
4. **Fix `resize()` and `putChunk`** (the two related bugs above), and size the array to
   exactly cover load distance plus margin, so in-range chunks never collide.
   *Done:* `resize()` unloads and saves a chunk that no longer fits, or that loses its new
   slot to a chunk nearer the centre (`fits()` spans `2 × mask + 1`, the array `mask + 1`);
   `putChunk` was fixed by `evict` in step 2. Checked in game (2026-12-19): shrinking
   256 → 128 → 64 logged no errors, and a chest placed before shrinking was there after
   flying back. Exact sizing is left to [region-level-caches.md](region-level-caches.md),
   which replaces the array; at these distances the power of two is 256 either way.
5. **Later:** replace the wrap-around array with regions of 32×32 chunks; see
   [region-level-caches.md](region-level-caches.md).

## Things that must keep working

- **Decoration:** `putChunk` decorates a chunk once its +x, +z and +xz neighbours exist.
  An unloaded undecorated chunk is saved with `TerrainPopulated = false` and decorated after
  it loads again.
- **Light:** a light-pending chunk is saved with `AcLightPending` and finishes after it
  loads again; borders are reconciled on load. Check that unloading in the middle of the
  3×3 `finishLightAround` neighbourhood doesn't leave chunks pending forever at the edge.
- **Saving:** every unload goes through the async save queue; `flush()` on exit must still
  wait for all of them (the save queue deadlock in `AsyncMcRegionChunkStorage` is fixed).
- **Rendering:** render chunks only read through `level.getChunk` while meshing; make sure
  nothing keeps a reference to an unloaded `LevelChunk`.

## Check

`W:` stays near the load-distance count while flying in a straight line for minutes; heap
after GC stays flat (JFR `jdk.GCHeapSummary`); no extra saves or reloads of chunks at the
edge (count unloads per second); exiting a world still saves everything.

*Checked 2026-12-19* (JFR, 184 s, new world, render distance 64, after steps 1–4 and the
per-section requests): heap after G1's mixed collections stayed at 0.37–0.52 GiB for the
whole flight, and after young collections at 0.5–0.8 GiB, with no upward trend. Young pauses
settled at 3–4 ms (one 49 ms pause while the world loaded). Before, on 2026-12-18, live
heap after GC rose 1.6 → 4.8 GiB over a 2.5 min flight and young pauses grew 7 → 40 ms.
Not checked: unloads per second at the edge.
