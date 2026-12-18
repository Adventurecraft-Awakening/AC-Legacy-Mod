# Copy SNBT from chat

Let the SNBT that `/data get` prints be copied: hovering it shows a hint, and clicking copies the
whole tag at full precision. The chat display rounds floats to fewer significant digits, so the
two texts differ on purpose. Modern vanilla does this with a `copy_to_clipboard` click event and
a `show_text` hover event on a chat component; `/seed` uses them (from memory; check in a mapped
jar).

## Now

- `DataCommand` builds the chat node with `NodeBuilderTagVisitor`, which folds long arrays into
  `<...>`. The text on screen is not always the whole tag.
- `SnbtTagVisitor` writes the plain SNBT string, and `ClipboardHandler.setClipboard` sets the
  clipboard. It appends `float` and `double` with `StringBuilder.append`, the shortest text that
  reads back to the same value, so it is already full precision.
- Chat shows every digit as well: `NodeBuilderTagVisitor` makes a `NumberNode` per number, and
  `NumberNode.appendTo` reads only `PREFIX` from the style. `Style.NUMBER_FORMAT` exists but
  nothing reads it, and `NodeBuilderTagVisitor` has a TODO about it. A player's NBT shows
  `Pos: [3354.4022803442963d, 119.62000000476837d, ...]` and
  `Motion: [2.78403126250795E-6d, -0.07840000152587d, ...]`: doubles that came from floats carry
  float noise in the low digits, and small values take E notation.
- Chat has no hit testing. `renderChat` works out which lines are visible and where, inline, and
  `AC_ChatScreen.mouseClicked` only forwards to the message box.
- `RunStyleSchema` keeps bool and int properties only.

## Change

1. **Actions as style properties.** Object properties in `Style`, for example `CLICK` holding a
   `ClickAction` such as `CopyToClipboard(String text)`, and `HOVER` holding a `Node`.
   `DataCommand` puts both on the value node: the text to copy comes from `SnbtTagVisitor`, not
   from the folded display.
2. **Object properties in the layout.** `RunStyleSchema` encodes one as an index into a table of
   objects beside the ints, kept by the `TextLayout`. Equal objects share an index, so equal runs
   still merge. Chat's `RUN_SCHEMA` keeps the two new properties.
3. **Hit testing.** Move the geometry out of `renderChat` into a pass that both drawing and the
   chat screen use. From the mouse position, find the message and the line, then step through the
   line's spans with `measureText` until x passes the mouse. That gives the span and its style.
4. **Fewer digits in chat.** `NumberNode.appendTo` rounds floats and doubles to the significant
   digits a style property asks for, and `DataCommand` sets it on the printed node. An optional
   int such as `NumberNode.SIGNIFICANT_DIGITS` is cheaper than `NUMBER_FORMAT`: a `NumberFormat`
   allocates, isn't thread-safe, and rounds by fraction digits rather than significant digits.
   This step stands alone and could come first.
5. **Hover and click in `AC_ChatScreen`**, only while the chat screen is open. `render` draws the
   hover node in a tooltip box by the mouse, and `mouseClicked` runs the action.

**Size guess:** 150–250 lines, most of it in steps 2 and 3; step 4 alone is 20–40.

## Not before

Step 2 waits for a second object property to want a place in the layout, or for this feature.
