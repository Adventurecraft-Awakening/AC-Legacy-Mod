# Plan: async terrain generation, chunk status, delayed decoration

## Status (written end of 2026-12-16, updated 2026-12-17)

**Committed 2026-12-16**, not yet tested in game as a whole:
- Step 1 (defer `lightGap` until load; worked smoothly in game) and the clone fix in
  `ac$clone`. Step 1's `lightGap` replay was replaced on 2026-12-17 (chunk light is
  flood-filled at generation and finished once decoration is done; see
  [../lighting/README.md](../lighting/README.md)).
- Step 2: async source back on (ran under JFR for 241 s, no thread-check errors).
- Terrain types (AC Island / AC Infinite / Vanilla) on Create a Map. Vanilla saves a fresh
  `WorldGenProperties` (neutral noise factors) instead of the slider values, so `getHeights` needs
  no special case; `MixinDimension` is a plain `copyTo` again.
- Bedrock option for AC terrain (button right of the seed box).
- HUD `W: loaded/slots, Q: queued, R: ready, MB` line under `C:`.
- No scheduled ticks during decoration (`ACMod.chunkIsDecorating` around `postProcess`,
  checked in `ac$addToTickNextTick` after the `instaTick` branch). Like modern world generation:
  sand and gravel over caves stay floating. Nothing relies on tick scheduling during generation.
  On 2026-12-17 `instaTick` was limited to liquid ticks: fire next to a lava spring
  recursed until the stack overflowed.
- `TickNextTickData.hashCode` mixed with `HashCommon.mix` + `scripts/TickHashCheck.java`.
  Synthetic: 92.9 vs 598 ns/entry at 4M (HashSet add+remove), same at ≤100k. **Not measured in game
  since ticks stopped being scheduled during decoration**; it may not be worth keeping: measure first.

**Next, in this order:**
1. In-game check under JFR (`-PrunJvmArgs` below): new Vanilla map looks like b1.7.3; AC Island /
   Infinite unchanged; bedrock toggle; springs and lakes still flow; floating sand/gravel over caves
   expected; "Generating level" faster. From the recording: does `addToTickNextTick` still show up?
   If not, decide whether to keep the mixing hash.
2. Tick sets: linked sets are not wanted; the idea is per-region array-based sets. Bench (TickHashCheck):
   with the new hash, `HashSet` beats `ObjectOpenHashSet` at ≥100k (load 0.5 nearly closes it);
   `LongOpenHashSet` of packed keys wins at 1k–10k (11.6 vs 16.1, 17.3 vs 19.6 ns), loses at ≥1M
   (fastutil shrinks on remove: guess, untested; pre-size to check). Bench adds then removes in one
   order (favours HashSet node locality) and uses uniform positions (no chunk clustering). Per-region
   only pays if the time-ordered `TreeSet` moves per region too. Now that ticks aren't scheduled during
   decoration the sets may be small anyway: count them first (HUD line, ~3 lines).
3. Spawn search fix (~25 lines): pass Create a Map's `WorldGenProperties` through `getWorld` →
   `ExWorld.createWorld` → `initWorld`, copy before `createLevelSource` when the world is new; drop
   the GUI's field copying and `updateChunkProvider` (only caller). Today the spawn is found with
   the default AC Island generator. The Vanilla-defaults `if` in `GuiCreateNewMap` moves with it.
4. `LevelData` copy constructor (`MixinWorldProperties.java` inject on `<init>(LevelData)`) copies
   only `brightness`; every other AC field resets. Vanilla `toggleDimension` uses it both ways, so a
   nether round trip would save defaults to level.dat. First check whether AC maps can reach the nether.
5. Plan step 3 (below), including dropping `loadQueue` tickets outside the radius: the HUD showed
   R: 357 ready tickets (27 MB) that `getChunk` never took. Overlaps with unloading chunks that
   leave the load distance: [chunk-cache-unloading.md](chunk-cache-unloading.md).
6. Plan step 4, delayed decoration: `postProcess` is 45.9% of main-thread samples (OreFeature 40%).
- Later: drop `--checkChunkThreads` from the default `runClient` args (`checkMainThread` showed 3.4% self).

**Measurements:** JFR recording (not kept), 241 s, 1 ms sampling,
render distance 124 (cache 256 wide = 65,536 slots): terrain generation moved to `World-Gen-Worker`
(10,958 samples vs 93,615 main). Live heap after full GC climbed 2.4 → 4.8 → 5.3 GiB; old-object
samples were all chunk arrays (80 KiB/chunk), consistent with the cache filling, not a leak; the
default heap is 6 GiB, so max render distance (63,504 chunks ≈ 4.8 GiB of arrays) can't fit.
Record with: `./gradlew runClient -PrunJvmArgs="-XX:+DebugNonSafepoints
-XX:StartFlightRecording=filename=<dir>/x-%p.jfr,settings=profile,dumponexit=true,jdk.ExecutionSample#period=1ms"`,
summarize with `java scripts/JfrProfile.java <jfr> main [focus method]`.

**In-game check, 2026-12-18 (partial step 1):** a reported "buggy" spot in an AC Infinite world
(seed 2, near x=3087, z=19837), made by a run of current code with the async source on, is not
an async bug as far as the save shows. Nothing lines up with chunk borders, and every chunk in a
radius of 12 is populated. A race would show as whole wrong 16×16 chunks. Two other causes fit:
- The coast is flat (land at y=63, water surface at y=63, floor at y=62), so one-block steps make
  long straight shorelines.
- The stripes are whole z-rows flipping between sand and dirt. This is vanilla
  `ImprovedNoise.add` (3D path): it caches gradients per y cell, and the sand noise puts world z
  on that axis. `buildAcSurfaces` makes the same call.

Not proven: no chunk was regenerated and compared. A direct test would be a command that generates
nearby chunks on the main thread and several times at once on the workers, then compares the raw
blocks (~60 lines). The debug screen showed an older commit for that run only because
`processResources` never rewrote `fabric.mod.json` (the build now resolves the git info lazily).

**Other open items:** `getTopSolidBlock` overwrite skips solid blocks from y=127 first (guess: roofed
maps); `MixinDimension` casts `createRandomLevelSource`'s return value safely only because the HEAD inject cancels first;
the saved `useImages` in level.dat is dead state; AC Infinite without bedrock can open caves into the void.

## What we know (verified in code)

- **The async generator already exists.** `MixinRandomLevelSource$clone` and
  `AC_ChunkProviderHeightMapGenerate` implement `AsyncChunkSource.loadAsync`: they clone the
  source (own `Random`, buffers, cave feature, `BiomeSource` copy) and run `getChunk(x, z)` on
  `WORLD_GEN_EXECUTOR`. `MixinChunkCache.init` turns it off (`asyncSource = null`, line 86).
- **Where the cascade comes from.** `RandomLevelSource.getChunk` ends with
  `LevelChunk.recalcHeightmap()`, which calls `lightGaps(x, z)` for all 256 columns, and that
  calls `lightGap(wx±1, wz±1, h)`. Vanilla `lightGap` starts with
  `this.level.getHeightmap(x, z)`. For edge columns that is a neighbouring chunk.
  `Level.getHeightmap` checks `hasChunk` first and returns 0 for unloaded chunks, so it
  never loads anything; but for loaded neighbours a worker goes through `ChunkCache.getChunk`,
  which writes `xLast`/`zLast`/`last` and races with the main thread. (Only a neighbour
  replaced between `hasChunk` and `getChunk` reaches `putChunk`'s `AssertionError`.)
  `MixinChunk.loadAwareUpdateLight` already defers the `updateLight` inside `lightGap`
  while the chunk isn't loaded, but not the `getHeightmap` lookup before it.
- **Decoration is the only stage that crosses chunk borders.** `putChunk` calls `postProcess`
  inline for the new chunk and for its -x, -z and -x-z neighbours, once their +x, +z and +xz
  neighbours exist. A feature that reaches an unloaded chunk loads it right then, which is the
  recursion.
- **Main-thread cost now** (JFR, previous run, main thread's Java time): terrain
  (`RandomLevelSource.getChunk`) 7.6%, decoration (`postProcess`) 4.6%.

## Chunk status

```
QUEUED → LOADING (disk I/O) ─┬─ found ───────────────→ READY
                             └─ missing → GENERATING ─→ READY       (off the main thread)
READY → IN_CACHE (lightLava, load(), deferred light)                (main thread, putChunk)
IN_CACHE → DECORATED (terrainPopulated)                             (main thread, budgeted)
DECORATED + the -x, -z, -x-z neighbours DECORATED → FINAL           (blocks no longer change
                                                                     from world generation)
```

The statuses up to READY live on the ticket. From IN_CACHE on, the chunk itself carries them:
`terrainPopulated` already exists, and FINAL can be computed from neighbours or cached.
Decorating chunk (x, z) writes into chunks x..x+1 × z..z+1, which is why FINAL needs the -x,
-z and -x-z neighbours.

## Steps, one commit each, cheapest first

1. **Keep terrain generation away from the level** (~30 lines). **Done**; the light
   part below was replaced by the commit "Light new chunks once world generation is done with them".
   `hasChunk` became an `@Overwrite` so the check allocates no callback; flag is
   `--checkChunkThreads`, on in `runClient`.
   - Inject at the head of `LevelChunk.lightGap` (cancellable). While `!loaded`, record
     `(x, z, height)` and return. In `doPostLoad`, replay the recorded gaps before
     `worldGenLight`.
   - The `lightGap` target of `loadAwareUpdateLight` then becomes dead; drop it there and keep
     `recalcHeight`.
   - Add a debug check that `ChunkCache.getChunk` and `hasChunk` run on the main thread,
     behind a flag, to catch any other worker-side access while testing.
   - Light at load stays as today. The replayed gaps can't load neighbours (`getHeightmap`
     checks `hasChunk`); missing neighbours read as height 0, as in vanilla.
2. **Turn the async source back on** (~5 lines, plus testing). Restore
   `asyncSource = source instanceof AsyncChunkSource acs ? acs : null`.
   `putChunk` still blocks in `ticket.get()` when a chunk is needed right away, but chunks
   requested ahead now generate on worker threads. Cloning per chunk allocates noise buffers
   lazily; a per-thread pool of clones can come later if JFR shows it.
3. **Status on tickets, and taking finished ones without blocking** (~60 lines).
   - Replace the `Supplier`-based `ChunkTicket` with a small class holding the future and
     its status. Add `isReady()` / `tryGet()`.
   - Add a main-thread step each frame (time-budgeted, nearest first) that moves READY
     tickets into the cache through the same code as `putChunk`, so `getChunk` rarely has
     to block.
4. **Delayed decoration** (~80 lines).
   - `putChunk` no longer calls `postProcess`. It adds the 4 candidates to a decoration
     queue (a `LongSet` of chunk keys).
   - A per-frame step decorates queued chunks, nearest to the player first, within a time
     budget. It skips chunks that were unloaded or are already populated, and leaves a chunk
     queued until its +x, +z and +xz neighbours are in the cache.
   - A feature that reaches an unloaded chunk still loads it synchronously (ticket join or
     synchronous generation). That chunk's candidates are queued, not decorated inline, so
     recursion stops after one level.
   - Callers that need decorated terrain now get a synchronous drain for the chunks they
     ask about: spawn search (`level.isFindingSpawn`), `ac$requestChunks(..., wait = true)`,
     and possibly saving. All callers of `getChunk` during startup need auditing.
5. **Mesh only FINAL terrain** (~50 lines).
   `selectChunksToRebuild` skips a render chunk unless its world chunk is FINAL, and leaves it
   pending. This avoids building a mesh and then building it again when trees appear.
   Neighbours that change later already mark render chunks dirty through `tileChanged`.
6. **Nearest-first ticket submission.** Bounded batches replace the
   bounding-box `ac$requestChunks`, and tickets that leave the radius get cancelled.
   Separate, can come after 1–5.

## Risks

- **Thread safety of the cloned generator.** The noise classes look unchanged after
  construction, but not every mixin on them, nor on `Biome`/`BiomeSource`, has been checked.
  `LevelChunk.<init>` calls `level.random.nextInt()` (`MixinChunk:84`); `java.util.Random` is
  thread-safe, so that's harmless apart from being nondeterministic, and I/O threads already
  do it.
- **Decoration order.** It changes with the player's path. Decoration RNG is seeded per chunk,
  but overlapping features (trees across borders) can come out differently than with vanilla's
  order. That already depends on how the player moves today.
- **Startup and spawn.** Anything that expects `getChunk` to return decorated terrain
  immediately needs the synchronous drain from step 4.
- **Saving undecorated chunks** stores `terrainPopulated = false`. Vanilla decorates those on
  a later load, so that should work, but it should be tested.

## Open questions

- Decoration and ticket budgets: fixed milliseconds per frame (say 2 ms), or derived from
  frame time?
- Run the per-frame steps from the render frame (`updateDirtyChunks`) or from the level tick
  (20 TPS)?
- Should meshing wait for FINAL (step 5), or mesh early and accept trees popping in?
- Should the per-thread clone pool be part of step 2, or wait for a profile?

## Testing

- Launching from a separate worktree needs its `run/` set up: Loom could not download assets
  into a new `run/resources`.
- After each step: fly over new terrain with JFR (`scripts/JfrProfile.java` in the main tree)
  and compare the main thread's share of `RandomLevelSource.getChunk` / `postProcess`.
  Check the log for the debug check from step 1.
