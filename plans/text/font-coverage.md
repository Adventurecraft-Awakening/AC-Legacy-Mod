# Draw more characters

The font draws ASCII and `¡£ª«¬®ÄÖÜßäöü`. Everything else shows another glyph or nothing.

**Status:** not started. Until then [NodeBuilderTagVisitor](../../src/main/java/dev/adventurecraft/awakening/nbt/NodeBuilderTagVisitor.java)
escapes what `ExTextRenderer.hasGlyph` rejects, so `/data get` shows `\u00e9` for `é`. Other text in chat and menus is still drawn wrong.

## Now

- `font/default.png` has 16×16 cells of 8×8 pixels in an order close to code page 437, not Latin-1.
  `font.txt` lists the chars of the cells from 32 on.
- [ExTextRenderer](../../src/main/java/dev/adventurecraft/awakening/extension/client/render/ExTextRenderer.java)
  `.getCharIndex` uses `font.txt` only for chars below 176. From 176 to 255 it takes
  the char's code as the cell, so `é` draws a theta. From 256 on nothing is drawn.
- AdventureCraft's font has `ÄÖÜßäöü` at their own codes, in place of box drawing glyphs. It also
  replaced the cells of `ñ` and `Ñ` with umlauts, so those two glyphs are gone.

## Font overrides

A texture pack can bring its own `font/default.png`, and nothing says which chars its cells hold. So
`hasGlyph` is fixed to AdventureCraft's font, and is wrong for a pack with another layout: with
vanilla's, `Ä` draws as box lines but isn't escaped. That is fine for now, as only `/data get` uses it.

The font is also made once at startup. Switching packs uploads the same image again (see
`registerTexture`), so a pack's font shows only after a restart.

A better way needs the layout to come with the font: a list of chars next to the image, like
`font.txt`, read from the same pack. `getCharIndex` and `hasGlyph` would both use it, and a pack
without one would get vanilla's layout.

## Ideas, cheapest first

1. **Use the cells that are there.** `font.txt` has cells for 37 more chars, such as `é`, `ç`, `å`
   and `ø`. Look them up there first, except the umlauts, and put `ñ` and `Ñ` back in the image.
   Check a texture pack with the vanilla layout too.
2. **More glyph pages** for chars from 256 on, as later Minecraft versions do. Char widths, cell
   lookup and texture coordinates assume one 256-glyph image, and `TextRendererState` binds one
   texture per batch.

Update `hasGlyph` with either. Scripts written right to left also need reordering, see "Not
planned" in [chat-line-splitter.md](chat-line-splitter.md).
