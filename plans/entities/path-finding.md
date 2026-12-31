# Search paths only when something changed

Make NPCs that can't reach their target cheap: search again after a block change nearby instead of on a timer,
and maybe replace the search itself with a hierarchical one.

**Status:** an idea, not scheduled. #187 made the search allocate less and retries a failed one only every
5 ticks. All sizes are guesses from reading the code.

## The problem

- **A search without a way is the slowest one.** `PathFinder` looks at every block it can walk to within 64 blocks
  of the target before it gives up.
- **Two kinds of NPC repeat it** (`continuePathing` in
  [AC_EntityLivingScript](../../src/main/java/dev/adventurecraft/awakening/entity/AC_EntityLivingScript.java)):
  1. **Stuck:** already as close as possible, so the search returns no path. Searched every 5 ticks since
     #187, and on every tick before.
  2. **Arrived next to a target it can't reach:** the search finds a path that ends where the NPC stands. Still
     searched every tick, as `onPathReached` runs at the end of each path, and maps with `repeat_path_reached`
     (the default) may rely on it running every tick.
     Keep the target itself, whatever else changes: it is what keeps an NPC where it was sent, and lets it go on once a
     blocked way opens. Searching also keeps the chunks around the NPC loaded.
- **Real maps do this a lot.** The scripts of "Spawned" send NPCs to random spots up to 15 blocks away, some of
  them probably inside walls. With 21 of them walking, about 6 had no path at any time (2026-12-27).

## Search again after a block change

- **Remember what a failed search saw:** the 16³ sections it visited, and how often each had changed by then.
  Search again only when one of them changed, the target moved to another block, or the NPC was moved.
- **Count changes per section** where the level sets a tile. Metadata has to count too, or an opened door goes
  unnoticed. So does a chunk that is loaded, as the search may have ended at its edge.
- **Arrived NPCs:** keep calling `onPathEnd` every tick, without the search, until something changes. Scripts then
  see the same calls as today.
- **Keep a slow timer** (a few seconds) as a fallback for changes that the counters miss.
- **Watch out for** blocks that change all the time in the area, such as flowing water, redstone or crops. They
  would bring back the timer's cost, so also keep a minimum delay.
- **Guess:** 100 to 150 lines.

## Cache attempted paths in entities

Let each entity keep its last few attempts: the block it stood on, the target, its size, and the result, also when
that was "no path". The change counters from above say whether an attempt still holds.

- **Helps when scripts ask again:** `pathToBlock` and `pathToEntity` search at once, even for the target that just
  failed. On "Spawned", scripts made about 13% of the allocations while NPCs walked, and one of the targets is
  always the NPC's start position.
- **The remembered search from above is a cache of one attempt.** Build it as such, and more attempts are a small
  step.
- **A found path can only be reused from the same block,** or from a block on it. `Path` also keeps its progress in
  `pos`, and `simplifyPath` changes its nodes, so reuse needs a copy.
- **Keep it small** (a guess: 4 attempts), as a found path keeps its nodes alive, and each node the ones before it
  through `cameFrom`. Don't save it with the entity.

## Hierarchical path finding

Split the world into regions, keep which regions connect, search over those first, and find the blocks only for
the next stretch. A target that can't be reached is then known after a few steps. A bigger rewrite:

- **Connections depend on the entity:** its width and height, and the game's rules (1 up, up to 3 down, no water or
  lava, closed doors, fences). Drops go one way only.
- **Regions must be rebuilt after block changes,** which needs the counters from above anyway. So that step is
  useful first, on its own.
- **Paths would look different.** Maps are tested with today's paths, so this may need a game rule, see
  [map-behavior-versions.md](../world/map-behavior-versions.md).

## Smaller costs in the search

- `refinedMoveBlockCheck` in
  [MixinPathNodeNavigator](../../src/main/java/dev/adventurecraft/awakening/mixin/entity/ai/pathing/MixinPathNodeNavigator.java)
  takes a box from the shared pool for every solid block, only to see if there is one. It was the hottest method on
  "Spawned" (21% of the Java samples). Full blocks don't need it.
- `BinaryHeap.downHeap` was second, with 12%.
- `Level.findPath` makes a new `PathFinder` each time, so its map and heap grow from small again.
- Monsters that see a player they can't reach also search every tick (`serverAiStep` in
  [MixinPathfinderMob](../../src/main/java/dev/adventurecraft/awakening/mixin/entity/MixinPathfinderMob.java)), but only
  within 16 blocks.

## How to measure

The local tag `local/path-finding-test`:

- `scripts/pathcheck.sh`: 300 searches in random terrain. Its hash over all paths shows whether a change alters
  any of them.
- `scripts/pathcheck.sh game`: 40 s on the map "Spawned" with its NPCs walking.

| 2026-12-27 | Per search | Main thread on "Spawned" | Entities per tick |
|---|---|---|---|
| Before | 3039 KB, 1.0 ms | 220 MB/s | 5.9 ms |
| Fence check without allocations | 542 KB, 0.8 ms | 57 MB/s | 5.2 ms |
| Also fastutil's map, and a retry every 5 ticks | 352 KB, 0.8 ms | 37 MB/s | 3.7 ms |

One run each, and the scripts pick their targets at random, so small differences mean nothing. With the retry,
path finding is still the largest part: its nodes alone are 37% of what is allocated.
