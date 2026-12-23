# Split styled nodes into lines of spans

Do this to draw node styles in chat: colors other than the 16 `§` colors first, then bold and the
other flags as `TextRendererState` learns them.

**Status:** steps 1-3 are done, in "Lay out styled nodes as spans and break them into lines"
and "Draw chat messages as styled spans". What remains is under "Later".

## Now

- `AC_ChatMessage.rebuild` flattens the node with `getString()`, which drops every style. It then
  cuts the string into `Line(String, width)` with `measureText(..., maxWidth, newLines = true)`.
- The only colors on screen are `§` codes inside the text. `TextRendererState.drawText` parses
  them every frame. `renderChat` also runs `formatText` over lines scrolled off the top so their
  codes carry over.
- Wrapping breaks at **any character**, not at spaces (`MixinTextRenderer2.measureText`).
- If a single character is wider than the line, `measureText` returns 0 chars and `rebuild`
  stops, which drops the rest of the message.
- Changing the chat width walks the node again, even though only the line breaks change.

## How modern vanilla does it (from memory; check against `StringSplitter` in a mapped jar)

`StringSplitter.splitLines` walks the component into flat (string, style) pieces.
`LineBreakFinder` steps through them codepoint by codepoint, using a width per (codepoint,
style); bold adds 1 px. It remembers the last space so it can break between words. Then it
**builds a new component tree for each line** from substrings of the pieces. When the text is
drawn, `FormattedCharSequence` and `Language.getVisualOrder` flatten each tree again and apply
ICU bidi reordering. So the text is flattened, split, rebuilt as trees and flattened once more.

## Change

Flatten once, and keep every later step as index ranges into that one buffer. No line ever
becomes a node again.

### 1. `TextLayout` and `LayoutFormatter` (`text/`)

- `LayoutFormatter extends Formatter`: `accept` appends the run to one `StringBuilder` and starts
  a span whenever the style differs from the previous span's.
- A `RunStyleSchema`, built from up to 32 bool and int `StyleProperty`s, says what a layout
  keeps and encodes it into ints: a header with one bit per property, then an int for each set bit
  that carries a value. A non-null bool is only its bit. All spans' encodings sit in one int
  array, with an offset per span; two runs merge when their ints are equal, so a property the
  schema doesn't keep starts no span. Chat keeps `COLOR` and `SHADOW_COLOR`.
- `RunStyle` implements `Style` over one decoded span, reused across spans. Spans keep values, not
  a snapshot of the `StyleStack`.
- `§` codes are turned into spans here, in `accept`, and removed from the buffer. This is the
  "do color-code conversion at higher levels" TODO in `AnsiFormatter`. After that, nothing reads
  `§` codes after the layout is built. `accept` pushes a code's values with `Formatter.push` and
  pops them at the end of the run or at `§r`. A lone `§` at the end of a run is dropped, as in
  vanilla, so two merged runs can't form a code.
- Result: `TextLayout(String text, int[] spanStarts, int[] styleOffsets, int[] styles)`.
- **Size guess:** 80–100 lines.

### 2. Line breaker over a layout (`text/`)

- `LineBreaker.split(TextLayout, TextMeasurer, int maxWidth)` returns
  `int[] lineStarts, lineEnds, lineWidths`.
- It goes span by span and calls `measureText(text, from, spanEnd, remaining, newLines = true)`.
  If that stops before the span ends, the line ends there. Later, when width depends on style
  (bold), the measurer also gets the span's `RunStyle`.
- It puts at least one character on each line, so an over-wide character no longer drops the
  rest of the message.
- It keeps **character wrap** for now, so lines break exactly where they do today. Word wrap
  (remember the last space and break there if there is one) is its own change later.
- It depends only on `TextMeasurer`, so it can be tested with a fake measurer that gives every
  character a fixed width.
- **Size guess:** 50–70 lines.

### 3. Chat uses it

- `AC_ChatMessage` keeps the `TextLayout`, walking the node again only when the `MutableNode`
  revision changes. It re-runs the breaker when the width changes.
- `renderChat` draws each line by going through the spans that overlap it. For each piece it
  sets the color (the span's, or white, with the message's alpha) and the shadow from it, calls
  `drawText(text, from, to, x, y)`, and adds the returned width to `x`.
- The `formatText` loop over skipped lines is removed, since no codes remain to carry over.
- This step touches only `renderChat` and `addMessage`.
- **Size guess:** about +50 / −40.

**Check:** messages without styles or `§` codes break into the same lines as before. Check this
on a long chat message at two chat widths, and on a `§`-colored message that wraps. `/data get`
on an entity shows the NBT highlight colors.

## Later, each its own change

- **Word wrap** in the breaker.
- **Bold, italic, underline, strikethrough** in `TextRendererState`. Bold also changes the width,
  so `TextMeasurer` gets the style.
- **Any RGB color:** `ChatFormat` colors are already RGB, so this works once step 3 lands.
- **ExceptionNode over several lines** ([styled-walk-leaf-nodes.md](styled-walk-leaf-nodes.md)):
  the layout formatter is where a leaf would be drawn its own way.

## Not planned

- **Bidi and shaping.** The font covers only chars below 256 (`ExTextRenderer.getCharIndex`), so
  there is no RTL script to reorder. If that changes, reordering goes per line at draw time; the
  layout stays in logical order.

## Decisions

- **Scope of `§` codes.** Inside a node, a code holds until the end of its text run, as in modern
  vanilla. `addMessage(String)` keeps the legacy rule: `ChatFormat.parseLegacy` turns the string
  into styled text nodes, and each code holds until `§r` or the end of the string. Both rules use
  `ChatFormat.getByLegacyCode`, as do the text renderer and the chat log: as in vanilla b1.7.3 and
  AdventureCraft, a code that isn't one of the 16 colors turns the text white (`§k`–`§o` too), and
  `§r` (lowercase only) is our addition. Bold and the like come from node styles only.
- **`RunStyle` mimics vanilla's `Style`** (one immutable value per run), but stored as packed ints
  whose layout a `RunStyleSchema` builds from a list of properties, so nothing about color,
  shadow or flags is hard-coded.
- **Tests:** a JUnit source set, starting with the layout, the line breaker and the legacy parser.
