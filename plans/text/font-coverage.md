# Draw more characters

The font draws ASCII and `¡£ª«¬®ÄÖÜßäöüƒ⌂`. Everything else shows another glyph or nothing.

**Status:** not started. `/data get` escapes what `ExTextRenderer.hasGlyph` rejects (`\u00e9` for `é`, in
[NodeBuilderTagVisitor](../../src/main/java/dev/adventurecraft/awakening/nbt/NodeBuilderTagVisitor.java));
other text in chat and menus is still drawn wrong.

## Now

- `font/default.png` has 16×16 cells of 8×8 pixels in an order close to code page 437. `font.txt` lists the
  chars of the cells from 32 on.
- [ExTextRenderer](../../src/main/java/dev/adventurecraft/awakening/extension/client/render/ExTextRenderer.java)
  `.getCharIndex` uses `font.txt` except from 176 to 255, where it takes the char's code as the cell, so
  `é` draws a theta. From 256 on, only `ƒ` and `⌂` are drawn. AdventureCraft always did this (except for
  `ƒ` and `⌂`, which it didn't draw), and maps depend on it.
- AdventureCraft's font has `ÄÖÜßäöü` at their own codes, in place of box drawing glyphs. The glyphs of `ñ`
  and `Ñ` are gone, replaced with umlauts. Cell 195 is empty, and 164, 182 and 188 are `ä`, `ö` and `ü`: the
  UTF-8 bytes of these letters, probably so that text misread as Latin-1 (`Ã¤`) still shows them.

## Font overrides

A texture pack can bring its own `font/default.png`, but nothing says which chars its cells hold. `hasGlyph`
is fixed to AdventureCraft's font, so with vanilla's, `Ä` draws as box lines but isn't escaped. Fine for now,
as only `/data get` uses it. The font is also made once at startup, so a pack's font shows only after a
restart (see `registerTexture`).

Better: a list of chars next to the image, like `font.txt`, read from the same pack and used by both
`getCharIndex` and `hasGlyph`. A pack without one keeps AdventureCraft's cells, as maps depend on them.

## Ideas

1. **More glyph pages** for chars from 256 on, as later Minecraft versions do. Char widths, cell lookup and
   texture coordinates assume one 256-glyph image, and `TextRendererState` binds one texture per batch.

Update `hasGlyph` with it. Scripts written right to left also need reordering, see "Not planned" in
[chat-line-splitter.md](chat-line-splitter.md).

## Ruled out

**Looking up 176 to 255 in `font.txt`,** which has cells for 37 more chars, such as `é`, `ç`, `å` and `ø`.
Maps depend on the cells that AdventureCraft chose: `Û` draws a solid block, for example, and `¼` is the
second byte of a misread `ü`.
