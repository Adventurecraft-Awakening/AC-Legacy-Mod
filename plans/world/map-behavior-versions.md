# Old maps keep old behavior

Improve how blocks, entities and scripts behave in new maps, while older maps keep working as their
authors tested them.

**Status:** decided to use game rules. Steps 1 and 2 are done; #1 and the music fades are left.

## Which changes need this

Only those where a plausible existing map breaks. A fix that restores what 0.6.0 did, or that no map can
have relied on, goes to every map. Left:

- **Memory trigger pulse (#1):** removing an unfired memory trigger triggers its targets for a moment
  (`onRemove` in
  [AC_BlockTriggerMemory](../../src/main/java/dev/adventurecraft/awakening/tile/AC_BlockTriggerMemory.java)).
  It annoys map makers who break the block, but a script or storage block that replaces it can rely on that.
- **Swapped music fades in scripts:** `sound.playMusic(name, fadeIn, fadeOut)` in
  [ScriptSound](../../src/main/java/dev/adventurecraft/awakening/script/ScriptSound.java) swaps the two
  numbers; the music block doesn't. Authors who tuned them by ear would hear a difference.
- **Java strings in scripts:** a rule that is off in new maps too, see
  [JavaScript strings, numbers and booleans](../scripts/javascript-primitives.md).

## What maps carry today

- **`acVersion`** on chunks and storage blocks says how their data is stored. Every save writes the
  current number, so it can't tell how old a map is.
- **`originallyFromAC`** in `level.dat` only tells original AdventureCraft maps from ours.
- **`gameRules`** in `level.dat`, since 0.6.0, holds every rule's value; one missing from the file gets its
  old value if it has one, else the default
  ([GameRules](../../src/main/java/dev/adventurecraft/awakening/world/GameRules.java)).
- **A new save copies its map's `level.dat`** and has its own from then on (`initWorld` in
  [MixinWorld](../../src/main/java/dev/adventurecraft/awakening/mixin/world/MixinWorld.java)).

## A game rule per behavior, with an old and a new value

A rule can have a second default, used for a `level.dat` that doesn't have the rule yet. Older maps and
saves then get the old behavior, new maps the new one, and the next save writes the value down, so the choice
stays with the map.

- Authors can switch an old map with `/gamerule`, one behavior at a time, and `level.dat` shows what it uses.
- Cost: every rule and its old code stay forever, so only breaking changes should get one.
- Rejected: one behavior version per map. An author would have to take all changes up to a
  version or none, and a map maker can't see what a number means.

## Steps

1. **Second default for rules.** Done: `register(name, value, oldValue)` and `useOldValues` in `GameRules`.
2. **`entity_description_hitbox` (#161).** Done, and checked in game with a new and an old map.
3. Add the rule for #1, and check it the same way: both maps, after a reload, and switched on in the old one.
4. Decide on the music fades.
5. List the rules in the wiki, with what an author should test after switching one.

## Open questions

- Should existing saves follow when an author switches a map? Today they keep their own rules.
- Should scripts read or set these rules? They have no access today.
- Is a map copied from an old one to start a new project old or new? Today it is old.

## Watch out for

- An older build drops rules it doesn't know when it saves (`FIXME` in `GameRules.load`), and the map
  then counts as old again.
- The `LevelData` copy constructor keeps no rules. It is used for a second dimension, which is off now (#8).
- Maps made with a development build after a rule is added keep its new value, even if the rule changes
  before the release.
