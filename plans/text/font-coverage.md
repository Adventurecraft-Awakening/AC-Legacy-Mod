# Draw more characters

The font draws ASCII and `¡£ª«¬®ÄÖÜßäöü`. Everything else shows another glyph or nothing.

**Status:** not started. `/data get` escapes what `ExTextRenderer.hasGlyph` rejects (`\u00e9` for `é`, in
[NodeBuilderTagVisitor](../../src/main/java/dev/adventurecraft/awakening/nbt/NodeBuilderTagVisitor.java));
other text in chat and menus is still drawn wrong.

## Now

- `font/default.png` has 16×16 cells of 8×8 pixels in an order close to code page 437. `font.txt` lists the
  chars of the cells from 32 on.
- [ExTextRenderer](../../src/main/java/dev/adventurecraft/awakening/extension/client/render/ExTextRenderer.java)
  `.getCharIndex` uses `font.txt` only below 176. From 176 to 255 it takes the char's code as the cell, so
  `é` draws a theta. From 256 on nothing is drawn.
- AdventureCraft's font has `ÄÖÜßäöü` at their own codes, in place of box drawing glyphs. The glyphs of `ñ`
  and `Ñ` are gone, replaced with umlauts.

## Font overrides

A texture pack can bring its own `font/default.png`, but nothing says which chars its cells hold. `hasGlyph`
is fixed to AdventureCraft's font, so with vanilla's, `Ä` draws as box lines but isn't escaped. Fine for now,
as only `/data get` uses it. The font is also made once at startup, so a pack's font shows only after a
restart (see `registerTexture`).

Better: a list of chars next to the image, like `font.txt`, read from the same pack and used by both
`getCharIndex` and `hasGlyph`. A pack without one gets vanilla's layout.

## Ideas, cheapest first

1. **Use the cells that are there.** `font.txt` has cells for 37 more chars, such as `é`, `ç`, `å` and `ø`.
   Look them up there first, except the umlauts, and put `ñ` and `Ñ` back in the image. Check a texture pack
   with the vanilla layout too.
2. **More glyph pages** for chars from 256 on, as later Minecraft versions do. Char widths, cell lookup and
   texture coordinates assume one 256-glyph image, and `TextRendererState` binds one texture per batch.

Update `hasGlyph` with either. Scripts written right to left also need reordering, see "Not planned" in
[chat-line-splitter.md](chat-line-splitter.md).
