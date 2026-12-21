# Breadth-first light engine with separate darkening and brightening

Replace the light update queue inherited from Beta with breadth-first passes over a small
window of chunks: one that removes light, one that adds it. Start with the border updates of
finished chunks, which only ever add light and are most of the queue's work today.

## Today

- **New chunks** are lit by `ChunkLight`: on the generation thread a sky spread within the chunk
  as temporary light (block light stays 0), then in full once world generation is done with the
  chunk (`ac$finishLight`, see [final-relight-off-main-thread.md](final-relight-off-main-thread.md)).
  The spread is raise-only and breadth-first (`IntFifoQueue` of `x << 11 | z << 7 | y`
  indices). Across borders, `updateLightAcrossBorder` queues `Level.updateLight` boxes only at
  the heights where a block on one side would rise; it skips unloaded and light-pending
  neighbours, and runs again when a chunk with finished light is loaded (`doPostLoad`).
- **Everything else** goes through `Level.updateLight` (`MixinWorld`): a box is dropped if the
  chunk at its centre isn't loaded, merged into one of the last 5 when that box grows by at most
  2 blocks of volume, else appended. `Level.updateLights` takes boxes last-in first-out, once
  per frame from `Minecraft.run`, until 64K blocks of volume are done (the last box may
  overshoot); `prepareLevel` drains it fully.
- **`LightUpdate.update`** (`MixinClass_417`) skips boxes over 32,768 blocks with a warning.
  Each block gets `max(source, brightest neighbour - max(opacity, 1))`, where the source is 15
  at or above the heightmap (sky) or `getBlockLightValue` (block light, a virtual call for every
  block); blocks with opacity 15 or more and no source get 0. On a change it writes through
  `Level.setBrightness`, which calls `tileChanged` for that block, and calls
  `updateLightIfOtherThan` on the -x, -y and -z neighbours, and on +x, +y and +z only near the
  far side of the box (the loop reaches the others).
- **`updateLightIfOtherThan`** (`MixinWorld`) queues a one-block box if the neighbour's stored
  light differs from the value given: 15 if it's sky-lit, and for block light
  `max(value, getBlockLightValue)`, as in vanilla. AC took the min until the commit "Take the
  larger of light and emission in updateLightIfOtherThan", so a dark
  water, glass or leaves block next to a new light was never queued and light from edits
  didn't pass into it. Check in game: torch next to water in a dark cave.
- **Overflow:** past 1,000,000 queued boxes the whole queue is dropped and counted (`LD:` on
  the debug screen), which leaves wrong light behind.
- **Storage:** `DataLayer` nibble arrays (two 4-bit values per byte, `public final byte[]`).
  Mesh building copies them on the main thread (`LevelRegion.read`). Chunk saves build their tag
  on the main thread and copy the arrays; the worker only writes it.

**Cost.** JFR 2026-12-19 (new world, render distance 64, flying): `LightUpdate.update` is
6.5% of main-thread samples, 6–9% per 20 s. Its callees: `updateLightIfOtherThan` 28%,
`maxOrGetBrightness` 25%, self 17%, `Level.getBrightness` 12.5%, `hasChunksAt` 5.5%,
`setBrightness` 4.7%, `isSkyLit` 4%: mostly reaching blocks through the level. In that flight
`setTileAndData` calls no light updates (pending chunks take the heightmap-only branch), so the
queue is mostly the border updates (a guess; step 1 checks it).

## Problems with that

- **Stale light.** Recomputing a block from its neighbours can't remove light that only
  neighbours supply to each other: after a source goes, a loop of blocks keeps itself lit.
  Generation avoids this (temporary light never leaks across borders), edits don't.
- **Wasted work.** Every block goes through `Level` and `ChunkCache.getChunk`; a changed block
  queues up to six one-block boxes, including the one its light came from; each changed block
  marks render chunks dirty on its own.
- **Overflow.** A big enough change drops all pending light.
- **Temporary light leaks into finished chunks.** A light-pending chunk's sky light is computed
  before decoration, so it is brighter than final under the trees that decoration adds later.
  `LightUpdate.update` reads neighbours across chunk borders without checking the pending
  state, so an update on a finished chunk's border column can copy that value across. The
  finish's border pass only raises light (it assumes neither side holds light from the other),
  so the error stays on both sides. Plausible from reading the code, and rare (it needs an
  update on a border next to a pending chunk); not reproduced.
- **Edits and new chunks disagreed** on light through non-air blocks while
  `updateLightIfOtherThan` took the min. Fixed by "Take the larger of light and emission in
  updateLightIfOtherThan". Open: AC maps' stored light near water, glass and leaves may differ
  from what edits now produce; untested in game.

## Plan, cheapest first

1. **Count where queued light comes from (temporary, ~40 lines, reverted after).** Write a
   `LightUpdateStats` (the light update diagnostics tried earlier are not part of these PRs)
   with sources: finish borders, load borders,
   `setTileAndData`, `lightGap`, other. Fly 2 minutes over new terrain at render distance 64
   and note boxes and volume per source per 10 s in this plan. If the borders are most of it,
   step 2 is worth doing on its own.
2. **Brightening pass across chunks for the border updates (~150 lines).** New class
   `world/level/light/ChunkWindowLight` (plain class, main thread only, one per `Level`):
   - `begin(Level level, LightLayer layer, int cx, int cz)` holds the 3×3 chunks around
     (cx, cz). Unloaded and light-pending chunks are left out and act as walls. Each slot
     keeps the chunk's `blocks` and light array rather than the chunk, so `/lightcheck` below
     can run the same pass over copies.
   - `raise(int x, int y, int z, int value)` sets a block to `value` if that's brighter and
     queues it.
   - `run()` spreads breadth-first: a neighbour becomes `value - max(opacity, 1)` if that's
     brighter. Writes go straight into the chunks' `DataLayer` arrays. At the end it calls
     `setTilesDirty` once per touched 16×16×16 section (an 8-bit mask per chunk) and
     `updateLightHash` once per touched chunk.
   - Queue entries are ints in the existing `IntFifoQueue`: window x (0..47, 6 bits), window z
     (6 bits), y (7 bits), and the 6 directions still to try (6 bits). Leaving out the
     direction light came from is old step 1's idea; it saves about one neighbour check in six,
     which wasn't worth its code inside `ChunkLight.spread` alone (guess: 0.2% of main), but
     costs nothing here.
   - Light from a border seed travels at most 14 blocks, so it stays inside the window.
   - `updateLightAcrossBorder` keeps its byte-wise comparison, but instead of queueing boxes it
     calls `raise` for each block that would rise, then `run`. `ac$finishLight` and `doPostLoad`
     both use it.
   - Behaviour change: light-pending neighbours no longer get temporary light from a finished
     chunk (the `LightUpdate` path wrote into them); their own finish recomputes them anyway.
   - **Pending chunks read as dark.** A neighbour read that lands in a light-pending chunk
     counts as 0, for both layers, including the read of the block below (`y - 1`). The
     window already leaves pending chunks out, so this is the empty slot. Writes into a pending
     chunk may stay in any path that has them, since the finish recomputes the chunk. The rule
     restores the invariant "a finished chunk never holds light derived from a pending one",
     which the finish's border pass ("can only rise") relies on; without it the pass is wrong
     (see "Temporary light leaks" above). Only a read that crosses a chunk edge (x or z at 0 or
     15) can land in another chunk, so only those pay for the check and the hot path inside a
     chunk is unchanged. Build it into this queue's neighbour read rather than patching
     `LightUpdate`: until step 4 replaces that path, edits and queued boxes still leak.
   - Measure the rule: add a counter of edge reads that hit a pending chunk to the light update
     diagnostics (not part of these PRs; its `LS:` line), and run `/lightcheck` below before
     and after, looking at differing blocks next to recently finished chunks.
   - Measure: JFR as in the relight plan; `LightUpdate.update` should mostly vanish, and the
     new pass should cost much less (guess: a fifth). Add a `/lightcheck` command (~50 lines,
     kept for steps 3–4): relight the 3×3 chunks around the player into copies (column sky
     and emitters as seeds, then this pass over the copies) and count blocks of the centre
     chunk that differ from stored light. Light from outside the 3×3 can't reach the centre
     chunk (it would travel 16 blocks or more), so the centre is exact.
3. **Darkening, and block changes through the engine (~250 lines).** Extend the class with a
   darkening queue and route `ac$setTileAndData`'s non-pending branch through it.
   - Seeds per changed block, per layer: compare its **stored** light with what it should be
     now (`max(source, brightest neighbour - max(opacity, 1))`, the source being 15 for sky
     at or above the new heightmap, or `getBlockLightValue` at the position). Not old against
     new tile properties: positional-light blocks can't tell their old light. Lower: set it to
     its source and queue it for darkening with its old value. Higher: raise it.
   - Sky also changes down a column when the heightmap moves from `h0` to `h1`
     (`recalcHeightOnly` can return both). If it rises, blocks `h0..h1-1` stop being sky
     sources: darken them with old value 15. If it falls, blocks `h1..h0-1` become sources:
     raise them to 15. This replaces `recalcHeight`'s light part and `lightGaps`.
   - **Darkening pass first:** for each queued block with old value `v`, each neighbour with
     light `l > 0`: if `l <= v - max(opacity, 1)` it may have been lit from here, so set it to
     its own source and queue it for darkening with `l` (and for brightening if its source is
     above 0). Otherwise it is lit from elsewhere and goes into the brightening queue to refill
     the gap. (At most, not exactly equal: stale light from the old queue gets cleared too.)
   - **Brightening pass second,** as in step 2.
   - Batch: changes go into a per-chunk list during the tick and run at the start of
     `Level.updateLights` each frame, one window per chunk with changes; what doesn't fit a time
     budget waits for the next frame. Reads between the change and the frame see old light, as
     with the queue today.
   - With all changes inside the centre chunk and light consistent, nothing reaches past the
     3×3 window. Count entries that would leave it (debug counter on the `L:` line); expected 0.
   - The engine follows vanilla's rule, as `updateLightIfOtherThan` already does (done in "Take
     the larger of light and emission in updateLightIfOtherThan"), so edits light water, glass
     and leaves as they do today.
   - Keep `Level.updateLight` working for the remaining callers.
4. **Retire `LightUpdate` (~80 lines).** Remaining callers of `Level.updateLight`:
   `recalcHeight` and `lightGap` (now bypassed in `setTileAndData`), `doPostLoad`'s
   `worldGenLight` replay, and the clear-water option (`MixinGameOptions.updateWaterOpacity`,
   which zeroes sky light and calls vanilla `recalcHeightmap` on every loaded chunk). The first
   become engine seeds; the water option relights each chunk with `ChunkLight.sky` plus the
   border pass. Make `Level.updateLight` seed every block of the box as in step 3. Then drop
   the 1,000,000 cap, the `LD:` counter and the 64K-volume budget for a time budget; leftovers
   wait for the next frame.
5. **Light arrays readable while written** (only if the engine itself moves off the main
   thread). Each section keeps a light array that one writer updates and a published copy that
   readers use, swapped when a batch is done. The final relight off the main thread doesn't
   need this: it computes into fresh arrays and copies them in on the main thread.
6. **Player torch as a flood fill (~80 lines, after step 2).** `AC_PlayerTorch.markBlocksDirty`
   fills its 31³ cache by distance from the torch plus 1.5 times each block's opacity, so the
   light goes through walls and a made-up falloff hides it (its TODO). Spread the torch with step
   2's brightening pass into that cache instead: it loses `max(1, opacity)` per block like world
   light and stops at walls, and the 1.5 factor goes.
   - Keep the light moving smoothly within a block: seed the blocks around the torch with
     fractional values from its exact position. It doesn't have to match today's light exactly.
   - Mark only the sections the fill lit above the world's light (each lit block's ±1
     neighbourhood, as `tileChanged` does), plus, after a move, the sections lit at the previous
     position (today one `setTilesDirty` over the old box). That replaces up to ~30k
     `sendTileUpdated` calls per move with at most ~64 section marks.
   - Check: walk and fly (speed 20) with a torch along a wall, in a cave and at negative
     coordinates; no light through walls and no bright patches left behind. JFR share of
     `markBlocksDirty` before and after.

## Things to keep working

- AC blocks with light per position (`getBlockLightValue`: light bulbs, trigger and
  redstone-power blocks). A bulb toggles by setting air and back (`AC_BlockLightBulb`), and its
  GUI sets the same id with new metadata; both reach `setTileAndData`.
- `ExBlock.neighborLit` blocks render with their neighbours' light, and the player torch
  (`AC_PlayerTorch`) is added at render time; neither is stored (step 6 changes how the torch is
  computed, not that).
- Dimensions without sky (`hasCeiling`) skip the sky layer.
- Saves: the light arrays keep their format. Light changes bump `lightHash` (the mesh cache key)
  and don't mark chunks unsaved, as today.
- `ac$finishLight`, the pending-light state and the border check on load. Light-pending chunks
  stay out of every window, and read as dark from the finished chunks beside them: a finished
  chunk never holds light derived from a pending one.

## Depends on, conflicts with

- [Palette-compressed chunks](../world/palette-compressed-chunks.md): its accessor step routes block
  reads through accessors. Read opacity and emission through one helper per window chunk, so
  the switch to palettes touches one place; per-palette tables then make those lookups cheaper.
  No conflict in order.
- [Final relight](final-relight-off-main-thread.md): independent. Its step 7 queues border
  updates at apply time, so it uses step 2's pass once both exist.

## Check

- Scenes: place and remove a torch in a cave; dig out the block under an overhang; close a hole
  in a cave roof (the stale-light case); fill a lake with blocks; a torch next to glass and
  under water; toggle a light bulb with a trigger; TNT in a lit cave; a large AC map-editing
  fill. After each, `/lightcheck` should report 0 differing blocks (from step 3 on; before that
  only after the border cases). Also fly into new terrain and run it next to the chunks that
  finished lately: it should stay 0 with the pending-as-dark rule, and the rule's counter
  shows how often the reads it covers happen.
- JFR as in the relight plan: main-thread share of light work while flying and while editing,
  allocation, and `L:` staying low.
