# Move the other in-game checks into game-checks

Requested by the user, 2026-12-29: the checks on local branches go into the mod in [game-checks](../../game-checks),
in a PR of their own after #194.

**Status:** not started. `ChatCheck` is there already and passes all of its checks.

## Now

- `game-checks` is a mod that depends on Adventurecraft and doesn't ship. `./gradlew runGameChecks` puts it on the
  classpath of the game, in a clean game folder, `game-checks/build/run`. What is in
  `game-checks/run-template` is copied there first: `options.txt`, and an empty map for each check. Then
  `game-checks/run`, which git ignores: files that are large, generated, or can't be committed for their license.
- Its mixin of `Minecraft` calls `ChatCheck` before each tick and after each frame. The priority is 1100, as the mixin
  of Adventurecraft overwrites both methods, and Mixin should refuse to inject into them with the same priority or a
  lower one (from memory, not tried).
- `./gradlew build` compiles it, so a change that breaks a check shows up in CI. CI doesn't run the checks yet.
- The other checks are in `src/main` of local tags that were never meant for `main`, each with lines of its own in the
  mixins there. That is why they went stale.
- `ChatCheck` doesn't cover `/data get`, and those of chat history are only in the older one on `local/checks`. It doesn't
  count failed screenshots, says only the number of a step that timed out, is disturbed by the real mouse and by Shift,
  and has the unused `pick` and `more`.

## The checks

Hooks and lines were read on the tags. None has been moved or compiled against `main` yet.

| Check | Tag | Lines | What it checks | Hooks besides the tick |
|---|---|---|---|---|
| `LightCheck` | `local/checks` | 376 | Torches at chunk borders after a reload | A switch in `MixinChunk`, see below |
| `HoleCheck` | `local/checks` | 141 | Sections without a mesh after far teleports | None |
| `FixCheck` | `local/checks` | 584 | Fixes of issues: blocks, paths, chat, steps | None |
| `RenderCheck` | `local/checks` | 435 | Flight, rebuilds and fog, for #169 and #173 | None |
| `SpawnedCheck` | `local/script-scope-test` | 415 | Script variables around a save and reload | None |
| `PathCheck` | `local/path-finding-test` | 129 | Time of path finding, 40 s | The time of `level.tickEntities()` |
| `DoorCheck` | `local/checks` | 985 | Upgrade of locked doors, and how they are drawn | 3 in `MixinClass_66` |
| `AuditCheck` | `local/checks` | 1,176 | Fixes of the threading audit | 3 in `MixinClass_66` |

## Design (proposed, not yet discussed)

1. **Choose the checks:** `./gradlew runGameChecks -Pchecks=light,hole`, passed on as a system property. Without it,
   all that need nothing from outside the repo run. Each check has its own property now (`ac.lightcheck`,
   `ac.check.paths` and so on), which only worked as one ran at a time.
2. **One game start for several checks,** since each start opens a window and blocks other work on the machine. A
   check must then say that it is done, or that it threw, where it now closes the game with `mc.stop()` or `halt(1)`.
   The runner starts the next one from the title screen, and stops the game after the last.
3. **Fail the build** if a check failed: done for `ChatCheck`. It writes `result.txt` into the game folder, and
   `runGameChecks` fails if a check failed or the file is missing, as after a crash. The exit code is 0 even then. The
   runner has to write that file after the last check.
4. **Share the driver.** There are two kinds: `ChatCheck` has a list of steps that run between frames, while
   `LightCheck` and `PathCheck` have a thread that hands tasks to the tick and waits for them. The second reads like a
   normal program. Take both over as they are first, and only share the code that is the same: opening and leaving
   worlds, holding the player in place, `PASS` and `FAIL` lines, and screenshots.
5. **Clean up by folder,** not by script. The scripts (`lightcheck.sh`, `auditcheck.sh`, `doorcheck.sh`) mostly make
   maps, refuse to run over old saves, and filter the log. With `resetGameChecks`, the first two aren't needed. A check that needs a
   restart, like `AuditCheck` with `build` and then `verify`, must keep the folder for its second start.

### In CI

Decided by the user, 2026-12-29: CI may run the checks. Comparing screenshots there is unnecessary for now, so they are
only for looking at.

- **A job of its own,** next to the one in [wiki-assets.yml](../../.github/workflows/wiki-assets.yml), which starts the
  game already: `xvfb-run` with Mesa's software renderer (llvmpipe), and `ALSOFT_DRIVERS=null` for sound. The setup is
  the same, so it could be shared.
- **Upload the log and the screenshots,** also if a check failed, as nobody sees the window.
- **Start with `ChatCheck`,** and add others once they pass there several times in a row. Not tried yet, and may differ:
  - The software renderer is slow, and checks wait a number of ticks or frames. `ChatCheck` gives a message 20 ticks.
  - `RenderCheck` and the far teleports of `HoleCheck` draw a lot of terrain. They may need a smaller view distance, or
    only run by hand or on a schedule.

### Hooks

- **`LightCheck`:** drop its switch, `borderCheck`. It turns off the comparison of light with the neighbours when a
  chunk loads, to show the bug without the fix. A check against regressions only needs it on, and then no mixin.
- **`DoorCheck` and `AuditCheck`:** their notes in `MixinClass_66` record when a section is read, submitted and reset.
  As mixins of this mod they would inject into methods that Adventurecraft adds, such as `ac$readWorldData`, with a
  higher priority too. The notes are inside of the methods, next to locals such as `region`, so this may need `@Local`
  of MixinExtras, or a note at the start or end of the method instead.
- **`PathCheck`:** `@WrapOperation` around `level.tickEntities()` can take the time.
- **Package-private members:** `LightCheck`, `HoleCheck` and `AuditCheck` are in `world.level.chunk`. If they use such
  members (not checked), they can stay in a package with that name: `game-checks` is loaded by the same class loader.

### Files they need

- `LightCheck`, `HoleCheck` and `AuditCheck` start from a template `level.dat`, which was passed to the script. Put a
  small one in `game-checks/run-template`, or let them make a new world, as `ChatCheck` does with an empty map.
- `LightCheck` and `HoleCheck` need `viewDistance:12`, `AuditCheck` 16 (it timed out at 80), and `ChatCheck` runs with
  8. Each check can set it when it starts.
- `FixCheck` needs the maps `checknew` and `checkold` with a few scripts and `entitys/big.txt`. They are small, so
  they can go into `game-checks/run-template/maps`. `checkold` has a `level.dat` from before the hitbox rule.
- `PathCheck` and `SpawnedCheck` play the map "Spawned", which isn't in the repo. They can take its folder from a
  property, and be left out when all checks run.

## Steps

1. The runner: choosing, and one start for several, with `ChatCheck` alone. It still has to pass all of its checks.
2. The job in CI, with `ChatCheck`.
3. `HoleCheck` and `LightCheck`, the simplest. To see that they still find something, run each once with its fix
   undone: `hole` failed without `2eea3410`, and `light` fails without the border comparison (`45bb0b77`).
4. `FixCheck` and `RenderCheck`. Leave out what `ChatCheck` or a unit test covers by now, such as the chat part of
   `FixCheck`.
5. `SpawnedCheck` and `PathCheck`, if they are still of use. `PathCheck` measures and doesn't pass or fail.
6. `DoorCheck` and `AuditCheck`, the largest, with hooks in the renderer. Decide first which parts are worth keeping:
   both were written to check one batch of fixes.
7. Delete the checks from the local tags, once the User agrees: they decided to keep all `local/*` tags (2026-12-26).

A PR for 1 to 3 and one for each later step keeps them small.

## Running them until then

Each check drives the game by itself, opens a window, and is off unless its property is set. Check the tag out in a
worktree and merge `origin/main` in first. A new worktree has no assets yet: leave out `--offline`, or add
`-x downloadAssets`.

- **`AuditCheck`:** `scripts/auditcheck.sh build`, then `verify`, `holes`, `storage`. Last run: 20 of 20. To run it on newer
  code without merging (13 conflicts on 2026-12-30), take only `AuditCheck.java`, the script and the `AuditCheck.autoTick`
  line of `MixinMinecraft.tick`.
- **`LightCheck` and `HoleCheck`:** `scripts/lightcheck.sh light` or `hole`, then a template `level.dat`. They need no map or
  save `lightcheck` or `holecheck` from an earlier run, and take ~30 s and ~1 min.
- **`DoorCheck`:** `scripts/doorcheck.sh make`, then `old`, `light`, `rest`. Makes its own maps.
- **`ChatCheck`, the older one:** `-PrunJvmArgs=-Dac.chatcheck=1`, then `2`. Needs an empty `maps/chatcheck`, and no `run/saves`
  or `run/chat_history` from an earlier run. Mode 1 passed 53 of 53; mode 2 (25 checks) wasn't run on its last commits.
- **`RenderCheck`:** `-Dac.rendercheck=true`, and `-Dac.rendercheck.part=land` for only flight, rebuilds and fog. Makes the
  worlds `render3`, `rendernether` and `rendersky`; remove them from `maps/` and `run/saves/` to fly over new terrain
  again. On `local/checks` alone it only compiles.
- **`FixCheck`:** `-Dac.check=true`, or `-Dac.check.stepOnly=true` or `-Dac.check.paths=true` for a part. Last full run: 59 of
  59. `checknew` has no `level.dat`. Both maps need `scripts/count.js` (`var fired = fired ? fired + 1 : 1;`),
  `scripts/created.js` and `scripts/reached.js` (the same with `created` and `reached`), and `entitys/big.txt` (`width=3`,
  `height=2`, `onCreated=created.js`).
- **`SpawnedCheck`:** `-Dac.spawnedcheck=true`, with the game rule off and on. On the same tag, `scripts/scopecheck.sh` saves
  and loads script variables without the game, and prints what is saved and warned about.
- **`PathCheck`:** `scripts/pathcheck.sh game`. See [path-finding.md](../entities/path-finding.md).

Without the game, on a real `Level` with all mixins:

- **`local/remove-order-test`:** ~2.5 min.
- **`local/tile-entity-test`:** the tile entity bugs of #179, the video of #82 (`FallCases`), mob spawners with scripts
  (`SpawnerCases`) and mobs with riders (`RiderCases`). Rebase it onto `origin/main` first, as it needs #183. Fails if a
  case throws; writes `build/tile-entities-*.txt`.
- **`local/door-upgrade-test`:** locked doors against what 0.6.0 draws. Writes `build/doors.txt`. Its base is old:
  `git rebase --onto origin/main 8bfc2267` first (not tried).

## Not part of this

The tests on a real `Level` without the game (`local/remove-order-test`, `local/tile-entity-test`,
`local/door-upgrade-test`, and the test classes of `local/script-scope-test` and `local/path-finding-test`) are JUnit
tests. Since #189, tests run in Fabric Loader with mixins, so they may work in `src/test` with less setup (a guess,
not tried). The one for the order of removal takes about 2.5 minutes, too long for each build.
