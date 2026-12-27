# Old maps keep old behavior

Let us improve how blocks, entities and scripts behave in new maps, while maps made before the change
keep working as their authors tested them.

**Status:** decided to use game rules. The second default and the first rule, for #161, are on
`fix/all`. #1 and the music fades are left.

## Which changes need this

Only those where a plausible existing map breaks. A fix that restores what 0.6.0 did, or that no map
can have relied on, goes to every map.

Candidates left:

- **Memory trigger pulse (#1):** removing an unfired memory trigger triggers its targets for a moment
  (`onRemove` in
  [AC_BlockTriggerMemory](../../src/main/java/dev/adventurecraft/awakening/tile/AC_BlockTriggerMemory.java)).
  A script or storage block that replaces the block can use that to start something. It annoys map
  makers, who trigger it by breaking the block. #1 waits for this plan.
- **Swapped music fades in scripts:** `sound.playMusic(name, fadeIn, fadeOut)` in
  [ScriptSound](../../src/main/java/dev/adventurecraft/awakening/script/ScriptSound.java) uses the
  first number as the fade-out and the second as the fade-in; the music block passes them correctly.
  Authors who tuned the numbers by ear would hear a difference.

## What maps carry today

- **`acVersion`** is on chunks and storage blocks, and says how their data is stored. Every save
  writes the current number, so an old map gets it as soon as it is edited. It can't tell how old the
  map is.
- **`originallyFromAC`** in `level.dat` only tells original AdventureCraft maps from ours.
- **`gameRules`** in `level.dat`, since 0.6.0, holds every rule's value
  ([GameRules](../../src/main/java/dev/adventurecraft/awakening/world/GameRules.java)). A rule missing
  from the file gets its old value if it has one, else the same default as in a new map.
- **A new save starts from its map's `level.dat`**, all of it, and has its own from then on (`initWorld`
  in [MixinWorld](../../src/main/java/dev/adventurecraft/awakening/mixin/world/MixinWorld.java)). So
  whatever the map says there reaches its saves, and existing saves stay as they are.

## A game rule per behavior, with an old and a new value

A rule can have a second default: the value for a `level.dat` that doesn't have the rule yet. A map or
save made before the rule existed then gets the old behavior, and a new map gets the new one. Both are
written on the next save, so the choice stays with the map.

- Authors can switch an old map over with `/gamerule`, one behavior at a time, and test it.
- `level.dat` shows what a map uses, and no version numbers need explaining.
- Cost: every rule stays forever, along with the old code behind it. That is why only breaking changes
  should get one.

One behavior version per map was the alternative. An author would have to take all changes up to a
version or none, and a map maker can't see what a number means.

## Steps

1. **Second default for rules.** Done: `register(name, value, oldValue)` and `useOldValues` in
   `GameRules`, called where `LevelData` is read from a tag.
2. **`entity_description_hitbox` (#161).** Done. Checked in game with a new map and an old one, each
   after a reload, and with the rule switched on in the old one.
3. **`spawner_update_without_mobs` (#183).** Done. Off in new maps: a mob spawner that loads in an active
   trigger area no longer runs its OnUpdate script while it has no mobs. Tested without the game.
4. Add the rule for #1, and check it in game the same way.
5. Decide on the music fades.
6. List the rules in the wiki, with what an author should test after switching one.

## Open questions

- When an author switches a map over, should its existing saves follow? Today they don't: a save
  keeps its own rules.
- Should scripts be able to read or set these rules? They have no access to game rules today.
- Is a map copied from an old one to start a new project old or new? Today it is old, until its
  author changes the rules.

## Watch out for

- An older build drops rules it doesn't know when it saves (`FIXME` in `GameRules.load`), and the map
  then counts as old again.
- The `LevelData` copy constructor keeps no rules, only the light table. It is used for a second
  dimension, which is turned off now (#8).
- Test maps made with a development build after a rule is added keep the new value, even if the rule
  changes before the release.
