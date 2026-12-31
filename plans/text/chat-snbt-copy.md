# Copy SNBT from chat

Let the SNBT that `/data get` prints be copied: hovering shows a hint, and clicking copies the whole tag at
full precision, like modern vanilla's `copy_to_clipboard` and `show_text` events (from memory).

**Status:** not started. [Style](../../src/main/java/dev/adventurecraft/awakening/dom/Style.java) has object
properties (such as `LINK`, which chat ignores), but no click or hover action. Chat has no hit testing.

## Now

- The text on screen is not the value to copy:
  [NodeBuilderTagVisitor](../../src/main/java/dev/adventurecraft/awakening/nbt/NodeBuilderTagVisitor.java)
  folds long arrays into `<...>` and escapes chars the font lacks, and
  [DataCommand](../../src/main/java/dev/adventurecraft/awakening/commands/DataCommand.java) rounds numbers to
  6 significant digits.
- [SnbtTagVisitor](../../src/main/java/dev/adventurecraft/awakening/nbt/SnbtTagVisitor.java) already writes
  the whole tag at full precision, and
  [ClipboardHandler](../../src/main/java/dev/adventurecraft/awakening/common/ClipboardHandler.java)
  `.setClipboard` sets the clipboard.

## Change (150–250 lines, a guess, mostly steps 2 and 3)

1. **Actions as style properties:** for example `CLICK` holding a `ClickAction` such as
   `CopyToClipboard(String text)`, and `HOVER` holding a `Node`. DataCommand puts both on the value node, with
   the text from SnbtTagVisitor.
2. **Keep both properties in the layout:** add them to `DRAWN` of
   [StyleSchema](../../src/main/java/dev/adventurecraft/awakening/text/StyleSchema.java). Layouts can hold object
   properties, and runs whose objects are equal still merge, so actions need an `equals`.
3. **Hit testing.** Move the geometry out of `renderChat` in
   [MixinInGameHud](../../src/main/java/dev/adventurecraft/awakening/mixin/client/gui/MixinInGameHud.java)
   into a pass that drawing and the chat screen share. From the mouse position, find the message and line,
   then step through the line's spans with `measureText` until x passes the mouse.
4. **Hover and click** in
   [AC_ChatScreen](../../src/main/java/dev/adventurecraft/awakening/client/gui/AC_ChatScreen.java): `render`
   draws the hover node in a tooltip by the mouse, and `mouseClicked` runs the action.

Steps 2 to 4 are also what the buttons of [chat-snbt-tree.md](chat-snbt-tree.md) need.

## Copying the result of /eval

A click on a result of `/eval` copies all of it as JSON (User, 2026-12-31), with every item and at full precision, as chat folds
long arrays and rounds numbers. It needs steps 1 to 4 above.

- `JSON.stringify` already writes vectors as their fields (#189).
- The text on screen stays as it was when the code ran, so the JSON should be from then too. The objects may have changed by
  the time of the click.
- `JSON.stringify` runs `toJSON` and getters of scripts. That is fine right after `/eval`, but not on a hover or click.
- **`NaN` becomes `"NaN"`** (User), and `Infinity` and `-Infinity` likewise, so that they aren't lost. On its own, `NaN` is copied
  as it is.
- **An object inside itself** becomes `"[Circular]"` (User), and the rest is written as usual. An object that is only there
  twice is written twice, as JSON does. Both this and `NaN` fit in one replacer function for `JSON.stringify`, which keeps a
  stack of the objects around the current one.
- **Chromium** (read in the source of its DevTools on 2026-12-31, `toStringForClipboard` in `PageFunctions.ts`) uses plain
  `JSON.stringify`. So `NaN` inside an object becomes `null`, and functions and `undefined` are left out. If that fails, as for an
  object inside itself, it copies `String(object)`, which is only `[object Object]`. Node prints `[Circular *1]` in its console.
- Open: whether to leave out functions and `undefined`, too.
- Open: a limit for huge results, as the JSON is made for each `/eval`, whether it is copied or not.

## Copying a single tag

NodeBuilderTagVisitor could put the action on each tag's node, with the text taken from the tag, so the click
gives the true text where chat rounds, folds, drops `§` codes or escapes a char
([font-coverage.md](font-coverage.md)).

Open: whether a string tag copies as SNBT (quoted and escaped) or as its bare contents.
