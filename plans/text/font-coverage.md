# Draw more characters

The font draws ASCII, `§¡£ª«¬®ÄÖÜßäöüƒ⌂`, and 93 symbols, arrows, box lines and Greek letters above code 255.
Everything else shows another glyph or nothing.

**Status:** done for the glyphs in the image, except those whose chars have codes from 176 to 255, such as `é` and
`º` (see "Ruled out"). More would need new glyphs. `/data get` escapes what `ExTextRenderer.hasGlyph` rejects
(`\u00e9` for `é`, in
[NodeBuilderTagVisitor](../../src/main/java/dev/adventurecraft/awakening/nbt/NodeBuilderTagVisitor.java));
other text in chat and menus is still drawn wrong.

## Now

- `font/default.png` has 16×16 cells of 8×8 pixels in an order close to code page 437. `font/default.txt` next to
  it lists the char that each cell shows, with `�` for none.
- [ExTextRenderer](../../src/main/java/dev/adventurecraft/awakening/extension/client/render/ExTextRenderer.java)
  `.getCharIndex` looks chars up in that list, except from 176 to 255, where it takes the char's code as the cell,
  so `é` draws a theta. AdventureCraft always did this, and maps depend on it. It drew nothing from 256 on.
- `font.txt` is vanilla's and only decides what can be typed. It starts at cell 32, so it couldn't list the arrows,
  and vanilla servers kick players for chars outside of their own copy.
- AdventureCraft's font has `ÄÖÜßäöü` at their own codes, in place of box drawing glyphs. The glyphs of `ñ`
  and `Ñ` are gone, replaced with umlauts. Cell 195 is empty, and 164, 182 and 188 are `ä`, `ö` and `ü`: the
  UTF-8 bytes of these letters, so that text misread as Latin-1 (`Ã¤`) still shows them.

## Font overrides

A texture pack can bring its own `font/default.png`, but the list of AdventureCraft's font is used with it. With
vanilla's image, `Ä` draws as box lines but `hasGlyph` accepts it. Fine for now, as only `/data get` uses it. The font
is also made once at startup, so a pack's font shows only after a restart (see `registerTexture`). Maps can't replace
the font; those with their own draw it as sprites.

If needed, a pack could bring its own `font/default.txt`. A pack without one keeps AdventureCraft's cells, as maps
depend on them. Lists wouldn't be merged, since each describes one whole image.

## Encoding of scripts (ask mapmakers)

Scripts are read as Latin-1, whatever they are saved as. In UTF-8 scripts, `ä`, `ö` and `ü` still look right, but `ß`
draws as `ƒ` and `Ü` as `£`. Zelda Adventure has 491 scripts with UTF-8 and 45 with single bytes, but only 4 of its
strings are drawn wrong.

Reading a script as UTF-8 if it is valid, and as Latin-1 if not, would fix these, but break scripts that depend on the
misread text. Zelda Adventure has one: `chatColorPrint` in its `LoadACTools.js`, saved as UTF-8, cuts the first char
off `"§" + color + message`. That is the `Â` of a misread `Â§`. Read as UTF-8, it would cut off the `§` instead, and
the color code would show as text. So the encoding stays as it is, at least for old maps.

## Ideas

1. **More glyph pages** for chars from 256 on, as later Minecraft versions do. Char widths, cell lookup and
   texture coordinates assume one 256-glyph image, and `TextRendererState` binds one texture per batch.

Scripts written right to left also need reordering, see "Not planned" in
[chat-line-splitter.md](chat-line-splitter.md).

## Ruled out

**Looking up 176 to 255 in `font.txt`,** which has cells for 35 more chars, such as `é`, `ç`, `å` and `ø`.
Maps depend on the cells that AdventureCraft chose: `Û` draws a solid block, for example, and `¼` is the
second byte of a misread `ü`.
