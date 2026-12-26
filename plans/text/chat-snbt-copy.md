# Copy SNBT from chat

Let the SNBT that `/data get` prints be copied: hovering shows a hint, and clicking copies the whole
tag at full precision. Modern vanilla does this with `copy_to_clipboard` click and `show_text` hover
events, which `/seed` uses (from memory; check in a mapped jar).

**Status:** not started. [Style](../../src/main/java/dev/adventurecraft/awakening/dom/Style.java)
already has object properties (such as `LINK`, which chat ignores), but no click or hover action.

## Now

- The text on screen is not the value to copy:
  [NodeBuilderTagVisitor](../../src/main/java/dev/adventurecraft/awakening/nbt/NodeBuilderTagVisitor.java)
  folds long arrays into `<...>` and escapes chars the font lacks, and
  [DataCommand](../../src/main/java/dev/adventurecraft/awakening/commands/DataCommand.java) rounds
  numbers to 6 significant digits.
- [SnbtTagVisitor](../../src/main/java/dev/adventurecraft/awakening/nbt/SnbtTagVisitor.java) already
  writes the whole tag at full precision, and
  [ClipboardHandler](../../src/main/java/dev/adventurecraft/awakening/common/ClipboardHandler.java)
  `.setClipboard` sets the clipboard.
- Chat has no hit testing.

## Change

1. **Actions as style properties:** for example `CLICK` holding a `ClickAction` such as
   `CopyToClipboard(String text)`, and `HOVER` holding a `Node`. DataCommand puts both on the value
   node, with the text from SnbtTagVisitor, not from the folded display.
2. **Object properties in the layout.**
   [RunStyleSchema](../../src/main/java/dev/adventurecraft/awakening/text/RunStyleSchema.java)
   rejects them today. Encode one as an index into a table of objects beside the ints, kept by the
   `TextLayout`. Equal objects share an index, so equal runs still merge. Chat's `RUN_SCHEMA` keeps
   the two new properties.
3. **Hit testing.** Move the geometry out of `renderChat` in
   [MixinInGameHud](../../src/main/java/dev/adventurecraft/awakening/mixin/client/gui/MixinInGameHud.java)
   into a pass that drawing and the chat screen share. From the mouse position, find the message and
   line, then step through the line's spans with `measureText` until x passes the mouse.
4. **Hover and click** in
   [AC_ChatScreen](../../src/main/java/dev/adventurecraft/awakening/client/gui/AC_ChatScreen.java),
   only while it is open: `render` draws the hover node in a tooltip by the mouse, and
   `mouseClicked` runs the action.

**Size guess:** 150–250 lines, most of it in steps 2 and 3.

## Copying a single tag

Clicking one tag could copy just that tag. NodeBuilderTagVisitor would put the action on each tag's
node, with the text taken from the tag, not from what chat shows. So the click still gives the true
text where chat rounds, folds, drops `§` codes or escapes a char
([font-coverage.md](font-coverage.md)).

Open: whether a string tag copies as SNBT (quoted and escaped) or as its bare contents.

## Not before

Step 2 waits for this feature, or for a second object property that needs a place in the layout.
