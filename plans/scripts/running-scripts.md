# How scripts run, nest, sleep and are saved

What to know before changing [Script](../../src/main/java/dev/adventurecraft/awakening/script/Script.java),
[Timers](../../src/main/java/dev/adventurecraft/awakening/script/Timers.java) or
[ScopeTag](../../src/main/java/dev/adventurecraft/awakening/script/ScopeTag.java): how it works, why, and what is left.

**Status:** timers, promises and nesting are done. Ideas for saving more variables are at the end.

## Running and sleeping

- `Script.run` returns how far a script got: done, failed, or the `ScriptContinuation` of one that sleeps, on which the
  caller sets what waits for the value (User, 2026-12-31). The callbacks of promises run before a result or error is
  shown.
  - Ruled out: a `CompletableFuture`. Describing a result can run a `toString` of the script, and an error thrown there
    would end up in the future instead of in chat.
- `script.runScript()` returns null for a script that sleeps, so that scripts never get a continuation.
- **Rhino on another thread:** `Context.javaToJS` throws there unless the thread entered a context, and vanilla's
  `EntityIO.loadStatic` turns that into a skipped entity.
- Scripts can't use a `double[]` from Java ("Access to Java class "[D" is prohibited"). The script API returns `Object[]`,
  which works.

## Scripts inside others

A script can call `script.runScript()`, or change something whose own script then runs. Rhino refuses to start a script
with continuations inside another one, and
[MixinContext](../../src/main/java/dev/adventurecraft/awakening/mixin/js/MixinContext.java) turns that check off, since
0.6.0.

- **An audit found it safe** (2026-12-31), after fixing three things: a script inherited strict mode from the function
  around it, one that failed to start left a flag of Rhino set, and one that slept kept the frames of the outer scripts.
  With the last, a script that starts itself again after each sleep leaked, 416 B per run or far more with large locals.
- **Tested** with 3,000 random programs that nest, sleep, fail and use promises: 76,705 log lines were as in a model. The
  probes are on the local branch `exp/nested-top-calls`. `NestedScriptTest` has the short version.
- **No link to outer frames, but their locations** (User): Rhino links the first frame of a script to the last of the outer
  one, only for traces. [MixinInterpreter](../../src/main/java/dev/adventurecraft/awakening/mixin/js/MixinInterpreter.java)
  leaves that out, and
  [MixinRhinoException](../../src/main/java/dev/adventurecraft/awakening/mixin/js/MixinRhinoException.java) gives each error
  the locations of the outer scripts when it is made.
  - Ruled out: cutting the link when a script sleeps, as that writes to a final field by reflection. Cutting it past some
    depth needs reflection too, keeps the locals of finished scripts, and leaves gaps in traces.
  - Cost: a nested `new Error()` takes about 7 µs instead of 3 at one level.
- None of this matters to the local map "Spawned", the only one with scripts: they neither sleep nor call `runScript`.

## Timers and promises

`setTimeout` is in no release yet (0.6.0 lacks it), so its behavior broke no maps.

- An omitted delay is like 0. Callbacks can use `time.sleep()`. If one throws, the rest runs in the next call.
- Accepted by the User (2026-12-29): `setTimeout(f, 0)` loops run once per tick instead of twice, and timers due in the
  same tick run by due time instead of in the order they were set.
- `setTimeout(f, -5)` runs before an earlier `setTimeout(g, 0)`. Not fixed.
- Bound functions can't sleep, as Rhino only pauses functions from a script. Calling all through a script function,
  `function(f, args) { return f.apply(null, args); }`, worked in a probe. Not done.
- `time.sleep()` in a callback of a promise, or of a function such as `forEach`, gives an unfriendly error of Rhino.
- Errors of promises start with `Uncaught (in promise)`, as in browsers (User). Promises replace nothing that is done by
  hand today.

## Saving variables

Found while making the game rule `extended_script_persistence` (#186):

- **A chunk isn't marked unsaved when only script variables of its spawners or script blocks change,** so they can be
  lost, with or without the rule. A few lines would mark it after a script ran, but more chunks get saved.
- **`onCreated` of an NPC runs on every load** and overwrites restored variables. On "Spawned", the start position of the
  NPCs moves with each reload.
- **A `const` is never saved:** Rhino refuses to run a script whose const exists already, also as a const. Deleting it
  before the script runs worked too, but the User found it hacky.
- **Items** are `ScopeTransient` for now, as a `ScriptItem` wraps the live stack. Idea of the User: let `getItemInSlot`
  return an item that points at its entity or tile entity and slot, so that it can be saved.
  - Mobs keep their `EntityID` over a reload, dropped items don't.
  - The global scope loads before the player exists, so the container must be looked up on first use.
  - The item must follow its stack when it moves, as today, and an empty slot must stay `null`.
  - Scripts can't open chests yet. A guess: 150 to 250 lines.
