# Copy SNBT from chat

Let the SNBT that `/data get` prints be copied: hovering it shows a hint, and clicking copies the
whole tag at full precision. The chat display rounds floats, so the two texts differ on purpose.
Modern vanilla does this with a `copy_to_clipboard` click event and a `show_text` hover event on
a chat component; `/seed` uses them (from memory; check in a mapped jar).

## Now

- `DataCommand` builds the chat node with `NodeBuilderTagVisitor`, which folds long arrays into
  `<...>`. The text on screen is not always the whole tag.
- `SnbtTagVisitor` writes the plain SNBT string, and `ClipboardHandler.setClipboard` sets the
  clipboard. It appends `float` and `double` with `StringBuilder.append`, the shortest text that
  reads back to the same value, so it is already full precision.
- Chat already rounds: `DataCommand` sets `NumberNode.SIGNIFICANT_DIGITS` to 6 on what it prints,
  so `119.62000000476837d` shows as `119.62d`. `Style.NUMBER_FORMAT`, if set, goes first.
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
4. **Hover and click in `AC_ChatScreen`**, only while the chat screen is open. `render` draws the
   hover node in a tooltip box by the mouse, and `mouseClicked` runs the action.

**Size guess:** 150–250 lines, most of it in steps 2 and 3.

## Copying a single tag

Clicking one tag in the message could copy just that tag. `NodeBuilderTagVisitor` would put the
action on each tag's node, with the text taken from the tag, not from what chat shows. So chat may
round a number, fold an array or leave out `§` codes, and the click still gives the true text.

Open: whether a string tag copies as SNBT (quoted and escaped) or as its bare contents.

**Fix first:** `HexConvert.appendHex2` and `appendHex4` write their digits in reverse, so SNBT has
`\u7a00` for `§` instead of `\u00a7`. `JsonEscape.escapeChar` compares with `'n'`, `'t'` and so on
instead of `'\n'` and `'\t'`, so those chars also become (reversed) `\u` escapes. Copied text would
be wrong for any string with such chars.

## Not before

Step 2 waits for a second object property to want a place in the layout, or for this feature.
