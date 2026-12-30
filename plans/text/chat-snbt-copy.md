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

## Copying a single tag

NodeBuilderTagVisitor could put the action on each tag's node, with the text taken from the tag, so the click
gives the true text where chat rounds, folds, drops `§` codes or escapes a char
([font-coverage.md](font-coverage.md)).

Open: whether a string tag copies as SNBT (quoted and escaped) or as its bare contents.
