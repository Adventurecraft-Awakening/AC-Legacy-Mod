# Breadth-first light engine with separate darkening and brightening

Replace the light update queue inherited from Beta with breadth-first passes over a small window of
chunks: one that removes light, one that adds it. Start with the border updates of finished chunks,
which only ever add light and are probably most of the queue's work (step 1 checks it).

**Status:** no step is done. Next is step 2. One prerequisite fix is in: `updateLightIfOtherThan`
takes the larger of stored light and emission, as vanilla does.

## Code

- [ChunkLight](../../src/main/java/dev/adventurecraft/awakening/world/level/chunk/ChunkLight.java)
  lights new chunks, within one chunk (see [final relight](final-relight-off-main-thread.md)).
- [MixinChunk](../../src/main/java/dev/adventurecraft/awakening/mixin/world/chunk/MixinChunk.java)
  `updateLightAcrossBorder` queues the border updates; `ac$setTileAndData` queues edits.
- [MixinWorld](../../src/main/java/dev/adventurecraft/awakening/mixin/world/MixinWorld.java)
  `updateLight`, `updateLights`, `updateLightIfOtherThan`: the queue.
- [MixinClass_417](../../src/main/java/dev/adventurecraft/awakening/mixin/MixinClass_417.java):
  `LightUpdate.update`.
- Light layers are stored per 16-block section, with no flat array:
  [ExDataLayer](../../src/main/java/dev/adventurecraft/awakening/extension/world/level/chunk/ExDataLayer.java).
  Mesh building and chunk saves copy them on the main thread.

## Cost

JFR 2026-12-19 (new world, render distance 64, flying): `LightUpdate.update` was 6.5% of
main-thread samples, 6–9% per 20 s. Mostly reaching blocks through the level:
`updateLightIfOtherThan` 28%, `maxOrGetBrightness` 25%, self 17%, `Level.getBrightness` 12.5% of
it. A later flight with another setup (2026-12-20: copy of a saved new world, 2 min along +x,
main samples from 20 to 120 s) had it at 3.2 → 3.3% (before → after storing light per section).

## Problems with today's queue

- **Stale light.** Recomputing a block from its neighbours can't remove light that only neighbours
  supply to each other: after a source goes, a loop of blocks keeps itself lit. Generation avoids
  this (temporary light never leaks across borders), edits don't.
- **Wasted work.** Every block goes through `Level` and `ChunkCache.getChunk`; a changed block
  queues up to six one-block boxes; each marks render chunks dirty on its own.
- **Overflow.** Past 1,000,000 queued boxes the whole queue is dropped (`LD:` on the debug screen),
  which leaves wrong light behind.
- **Temporary light leaks into finished chunks.** A pending chunk's sky light is computed before
  decoration, so it is too bright under later trees. `LightUpdate.update` reads across chunk borders
  without checking for pending, so an update on a finished chunk's border can copy it over, and the
  border pass only raises light, so the error stays. Read from the code and rare; not reproduced.
- **Sky light depends on which updates ran.** The column walk (vanilla's and `ChunkLight.sky`) keeps
  15 less the opacities above all the way down a column, also through air under an overhang. The
  update rule takes the brightest neighbour less the opacity, counted as at least 1, so an update
  that passes such a block lowers it. Seen in one save: after toggling clear water on and off, 426 of
  11,123 chunks had other sky light than before; a second toggle gave the first one's light again.
- **Unchecked in game** since the `updateLightIfOtherThan` fix: a torch next to water in a dark
  cave, and whether AC maps' stored light near water, glass and leaves differs from what edits now
  produce.

## Plan, cheapest first

1. **Count where queued light comes from (temporary, ~40 lines, reverted after).** Sources: finish
   borders, load borders, `setTileAndData`, `lightGap`, other. Fly 2 minutes over new terrain at
   render distance 64 and note boxes and volume per source per 10 s here. If the borders are most
   of it, step 2 is worth doing on its own. Diagnostics with a similar split (`LS:` line) are in
   `local/benches:src/main/java/dev/adventurecraft/awakening/world/level/LightUpdateStats.java`; no
   results are recorded.
2. **Brightening pass across chunks for the border updates (~150 lines).** New class
   `world/level/light/ChunkWindowLight` (plain class, main thread only, one per `Level`):
   - `begin(Level level, LightLayer layer, int cx, int cz)` holds the 3×3 chunks around (cx, cz).
     Unloaded and light-pending chunks are left out and act as walls. Each slot keeps the chunk's
     `blocks` and light layer rather than the chunk, so `/lightcheck` can run the same pass over
     copies.
   - `raise(int x, int y, int z, int value)` sets a block to `value` if that's brighter and queues
     it.
   - `run()` spreads breadth-first: a neighbour becomes `value - max(opacity, 1)` if that's
     brighter. Writes go into the chunks' light layers. At the end it calls `setTilesDirty` once
     per touched 16×16×16 section (an 8-bit mask per chunk), and `updateLightHash` and `markUnsaved`
     once per touched chunk.
   - Queue entries are ints in the existing `IntFifoQueue`: window x (0..47, 6 bits), window z (6
     bits), y (7 bits), and the 6 directions still to try (6 bits). Leaving out the direction light
     came from saves about one neighbour check in six: not worth its code in `ChunkLight` alone
     (guess: 0.2% of main), free here.
   - Light from a border seed travels at most 14 blocks, so it stays inside the window.
   - `updateLightAcrossBorder` keeps its byte-wise comparison, but calls `raise` for each block
     that would rise, then `run`, instead of queueing boxes.
   - Behaviour change: light-pending neighbours no longer get temporary light from a finished
     chunk; their own finish recomputes them anyway.
   - **Pending chunks read as dark.** A neighbour read that lands in a light-pending chunk counts
     as 0, for both layers, including the read of the block below (`y - 1`). This keeps the
     invariant "a finished chunk never holds light derived from a pending one", which the border
     pass relies on. Writes into a pending chunk may stay, since the finish recomputes it. Only a
     read across a chunk edge (x or z at 0 or 15) needs the check, so the hot path inside a chunk
     is unchanged. Build it into this pass's neighbour read rather than patching `LightUpdate`:
     until step 4, edits and queued boxes still leak.
   - Measure the rule: count edge reads that hit a pending chunk in the diagnostics, and run
     `/lightcheck` before and after, looking at differing blocks next to recently finished chunks.
   - Measure: JFR as in the relight plan; `LightUpdate.update` should mostly vanish, and the new
     pass should cost much less (guess: a fifth).
   - Add `/lightcheck` (~50 lines, kept for steps 3–4): relight the 3×3 chunks around the player
     into copies (column sky and emitters as seeds, then this pass over the copies) and count
     blocks of the centre chunk that differ from stored light. The centre is exact, since light
     from outside the 3×3 would have to travel 16 blocks or more.
3. **Darkening, and block changes through the engine (~250 lines).** Add a darkening queue and
   route `ac$setTileAndData`'s non-pending branch through it.
   - Seeds per changed block, per layer: compare its **stored** light with what it should be now
     (`max(source, brightest neighbour - max(opacity, 1))`, the source being 15 for sky at or above
     the new heightmap, or `getBlockLightValue` at the position). Not old against new tile
     properties: positional-light blocks can't tell their old light. Lower: set it to its source
     and queue it for darkening with its old value. Higher: raise it.
   - Sky also changes down a column when the heightmap moves from `h0` to `h1` (`recalcHeightOnly`
     can be made to return both). If it rises, darken blocks `h0..h1-1` with old value 15. If it
     falls, raise blocks `h1..h0-1` to 15. This replaces `recalcHeight`'s light part and
     `lightGaps`.
   - **Darkening pass first:** for each queued block with old value `v`, each neighbour with light
     `l > 0`: if `l <= v - max(opacity, 1)` it may have been lit from here, so set it to its own
     source and queue it for darkening with `l` (and for brightening if its source is above 0).
     Otherwise it goes into the brightening queue to refill the gap. "At most", not "equal", so
     stale light from the old queue gets cleared too.
   - **Brightening pass second,** as in step 2.
   - Batch: changes go into a per-chunk list during the tick and run at the start of
     `Level.updateLights` each frame, one window per chunk with changes; what doesn't fit a time
     budget waits for the next frame. Reads in between see old light, as today.
   - With changes inside the centre chunk and light consistent, nothing reaches past the window.
     Count entries that would leave it (debug counter on the `L:` line); expected 0.
   - Keep vanilla's rule (at least as bright as it emits) and keep `Level.updateLight` working for
     the remaining callers.
4. **Retire `LightUpdate` (~80 lines).** Turn what still calls `Level.updateLight` (`recalcHeight`,
   `lightGap`, `doPostLoad`'s `worldGenLight` replay) into engine seeds. The clear-water option
   already relights with `ChunkLight` and the border pass. Make `Level.updateLight` seed every
   block of the box as in step 3. Then drop the 1,000,000 cap, the `LD:` counter and the
   64K-volume budget for a time budget; leftovers wait for the next frame.
5. **Light arrays readable while written** (only if the engine itself moves off the main thread).
   Each section keeps an array that one writer updates and a published copy that readers use,
   swapped when a batch is done. The off-thread final relight doesn't need this.
6. **Player torch as a flood fill (~80 lines, after step 2).**
   [AC_PlayerTorch](../../src/main/java/dev/adventurecraft/awakening/common/AC_PlayerTorch.java)
   `markBlocksDirty` fills its 31³ cache by distance plus 1.5 times each block's opacity, so light
   goes through walls and a made-up falloff hides it (its TODO). Spread the torch with step 2's
   pass into that cache instead: it loses `max(1, opacity)` per block and stops at walls, and the
   1.5 factor goes.
   - Keep the light moving smoothly within a block: seed the blocks around the torch with
     fractional values from its exact position. It needn't match today's light exactly.
   - Mark only the sections the fill lit above the world's light (each lit block's ±1
     neighbourhood, as `tileChanged` does), plus, after a move, those lit at the previous position.
     That replaces up to ~30k `sendTileUpdated` calls per move with at most ~64 section marks.
   - Check: walk and fly (speed 20) with a torch along a wall, in a cave and at negative
     coordinates; no light through walls and no bright patches left behind. JFR share of
     `markBlocksDirty` before and after.

## Open questions

- How the pass reads and writes the per-section light layers (step 2 was designed around flat
  arrays).

## Things to keep working

- AC blocks with light per position (`getBlockLightValue`: light bulbs, trigger and redstone-power
  blocks). A bulb toggles by setting air and back, and its GUI sets the same id with new metadata;
  both reach `setTileAndData`.
- `ExBlock.neighborLit` blocks and the player torch are render-time light; neither is stored.
- Dimensions without sky (`hasCeiling`) skip the sky layer.
- Saves: light keeps its format. Light changes bump `lightHash` (the mesh cache key) and mark the chunk
  unsaved (#185), also the neighbour that light crosses into. The passes write into the layers directly,
  so they must do both themselves.
- `ac$finishLight`, the pending-light state and the border check on load.

## Depends on, conflicts with

- [Palette-compressed chunks](../world/palette-compressed-chunks.md): read opacity and emission
  through one helper per window chunk, so the switch to palettes touches one place. No conflict in
  order.
- [Final relight](final-relight-off-main-thread.md): independent. Its step 7 queues border updates
  at apply time, so it uses step 2's pass once both exist.

## Check

- Scenes: place and remove a torch in a cave; dig out the block under an overhang; close a hole in
  a cave roof (stale light); fill a lake with blocks; a torch next to glass and under water; toggle
  a light bulb with a trigger; TNT in a lit cave; a large AC map-editing fill. After each,
  `/lightcheck` should report 0 differing blocks (from step 3 on; before that only after the border
  cases). Also fly into new terrain and run it next to recently finished chunks: it should stay 0
  with the pending-as-dark rule.
- JFR as in the relight plan: main-thread share of light work while flying and while editing,
  allocation, and `L:` staying low.
