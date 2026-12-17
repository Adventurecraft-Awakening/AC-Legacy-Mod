# Breadth-first light engine with separate darkening and brightening

Replace the light update queue inherited from Beta with breadth-first queues that remove light
in one pass and add it in another, remember which way light came from, and store light so it
can be read while it is updated.

## Today

- **New chunks** are lit by `ChunkLight`: column sky light, then a raise-only breadth-first
  spread inside the chunk (`IntFifoQueue` of packed `x << 11 | z << 7 | y` indices), finished
  once decoration is done (`ac$finishLight`), with light updates only at borders where a facing
  block would rise.
- **Everything else** (player edits, fluids, fire, scripts, border updates) goes through
  `Level.updateLight`: boxes are queued in `lightUpdates`, merged with one of the last 5 when
  the box barely grows, and drained last-in first-out at 64K blocks of volume per frame
  (`MixinWorld.updateLights`). `LightUpdate.update` (`MixinClass_417`) sets each block in a box
  to its brightest neighbour minus its opacity; each change queues one-block boxes for the
  neighbours (`updateLightIfOtherThan`).
- Past 1,000,000 queued boxes the whole queue is dropped (`LD:` on the debug screen), which
  leaves wrong light behind.
- Light lives in `DataLayer` nibble arrays (two 4-bit values per byte). Mesh building copies it
  on the main thread (`LevelRegion.read`), so nothing may write light off the main thread.

## Problems with that

- **Stale light.** Recomputing a block from its neighbours can't remove light that only
  neighbours supply to each other: after a source goes, a loop of blocks keeps itself lit.
  Generation avoids this (temporary light never leaks across borders), edits don't.
- **Wasted work.** A changed block queues all six neighbours, including the one its light came
  from, and every queued box costs a list entry and a box recompute.
- **Overflow.** A big enough change drops all pending light.

## Plan, cheapest first

1. **Remember the direction in `ChunkLight.spread`.** Store in each queue entry which of the
   six directions it may still spread to (6 bits next to the 15-bit index), and leave out the
   direction it came from. Self-contained; the spread is about 38% of `ac$finishLight`, so
   measure that share before and after.
2. **Breadth-first engine for one light layer** (a plain class, not a mixin), working on loaded
   chunks through a small cache of the last chunk looked up:
   - Queue entries are longs: block position, light level and the directions left.
   - **Darkening pass first:** start from blocks whose light must go down (opacity went up,
     emission went down, sky source covered). For each neighbour with light: if its light is
     exactly this block's old level minus its opacity, it was lit from here, so set it to its
     own emission (0 for most) and queue it for darkening too. Otherwise it is lit from
     elsewhere and goes into the brightening queue, to refill the gap.
   - **Brightening pass second:** spread from new sources and from the refill entries, raising
     neighbours whose light is lower than this level minus their opacity, as `ChunkLight` does.
   - Neighbours in unloaded chunks are skipped; the border check on load picks them up.
3. **Route block changes through it.** In `setTileAndData`, compare old and new opacity and
   emission and start the right pass for sky and block light; a heightmap change darkens or
   brightens the column below. Mark render chunks dirty once per changed section, not per block.
   Keep `Level.updateLight` working for other callers meanwhile.
4. **Retire `LightUpdate`.** Border updates and the remaining callers queue positions into the
   engine instead of boxes. Drop the 1,000,000 cap and the `LD:` counter; budget the queues by
   time per frame, and keep what's left for the next frame instead of dropping it.
5. **Light arrays readable while written.** Give each chunk section a light array that one
   writer updates and a published copy that readers use, swapped or copied when a batch of
   updates is done. Mesh building and other threads read the published copy. This is what
   [Final chunk relight on a worker thread](final-relight-off-main-thread.md) needs, and it
   would let the engine itself run off the main thread later.

## Things to keep working

- AC blocks with light per position (`getBlockLightValue`: light bulbs, trigger and
  redstone-power blocks) and `ExBlock.neighborLit` blocks, which render with their neighbours'
  light. The player torch (`AC_PlayerTorch`) is added at render time and not stored.
- Dimensions without sky (`hasCeiling`) skip the sky layer.
- Saves: the light arrays keep their format, so old saves load unchanged.
- `ac$finishLight`, the pending-light state and the border check on load.

## Check

Scenes: place and remove a torch in a cave; dig out the block under an overhang; close a hole
in a cave roof (the stale-light case); fill a lake with blocks. Light should match a full
relight of the same chunks. Then JFR: main-thread share of light work and allocation while
flying and while editing, plus `L:` staying low.
