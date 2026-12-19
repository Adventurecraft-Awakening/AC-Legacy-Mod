# Final chunk relight off the main thread

Do this if a profile shows `ac$finishLight` as a real share of main-thread time.

## Today

When world generation is done with a chunk (it and its -x, -z and -x-z neighbours are
decorated), `MixinChunkCache.finishLightAround` calls `ExChunk.ac$finishLight` on the main
thread. It recomputes the heightmap, column sky light, a sky flood fill, block light from each
block's emission and a block flood fill, then queues light updates across borders whose two
sides disagree.

Measured 2026-12-17 (render distance 64, flying through new terrain): 220–240 µs per chunk,
up to about 3,100 chunks per 10 s, so about 70 ms of main-thread time per second (~7%).

JFR 2026-12-19 (184 s, new world, render distance 64, after the emission table `90e2056c`):
`ac$finishLight` is 9.4% of main-thread samples. By callee: `ChunkLight.columnSky` 48%,
`ChunkLight.spread` 36%, self 6.6%, `recalcHeightmapOnly` 5.5%, `ac$emissionTable` 1.0%.
The per-block emission loop, about half of it before (~4.6% of main), is gone; the total
share is similar because runs differ in how much terrain they generate per second. What's
left is the sky column and the flood fills, which this plan moves off the main thread.

## Plan

1. **Snapshot on the main thread.** Copy `blocks` (32 KiB) and `heightMap`, plus the block
   light emission of the few blocks whose `getBlockLightValue` is not `Tile.lightEmission`
   (AC light bulbs, trigger and redstone-power blocks), since those need the level.
2. **Compute on a worker** (`ACMod.WORLD_GEN_EXECUTOR` or a small light executor):
   heightmap, column sky light and both flood fills from the snapshot, using `ChunkLight`
   as it is. The result is new `heightMap`, `skyLight` and `blockLight` arrays.
3. **Apply on the main thread** in a per-frame step: swap the arrays in, `updateLightHash`,
   `setTilesDirty`, then the border updates as today.

## Open points

- **Edits between snapshot and apply.** Player edits, fluids and fire can change the chunk
  meanwhile. Give chunks a modification counter: if it moved, apply anyway and queue light
  updates for the changed positions, or drop the result and snapshot again. Count how often
  it happens before choosing.
- **Order with neighbours.** The border step reads the neighbour's light, so it has to run
  at apply time, not on the worker. A neighbour still waiting for its result counts as
  pending, so the existing rule (a pending neighbour does both sides later) holds.
- **Rendering before apply.** Meshes built in between use the temporary light from
  generation. That's the same as today for pending chunks. Step 5 of
  [../world/async-world-generation.md](../world/async-world-generation.md) (mesh only FINAL
  terrain) would hide it.
- **Memory.** Each in-flight result holds about 32 KiB of light arrays; bound the queue.

## Check

Before: JFR main-thread share of `ac$finishLight`. After: the same, plus the "Light
finished" log line (it would then measure the apply step only) and a look at shadows under
overhangs and trees after fast flights.
