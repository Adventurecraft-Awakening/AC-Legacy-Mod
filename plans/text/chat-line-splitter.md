# Split styled nodes into lines of spans

Draw node styles in chat. The node is flattened once into one string with styled spans, and lines are index
ranges into it, so no line becomes a node again (unlike modern vanilla's `StringSplitter`, as
remembered; check in a mapped jar).

**Status:** layout, line breaker and chat are done (#168), and any RGB color draws. "Later" remains.

Code: [TextLayout](../../src/main/java/dev/adventurecraft/awakening/text/TextLayout.java),
[StyleSchema](../../src/main/java/dev/adventurecraft/awakening/text/StyleSchema.java),
[LegacyFormatter](../../src/main/java/dev/adventurecraft/awakening/chat/LegacyFormatter.java),
[LineBreaker](../../src/main/java/dev/adventurecraft/awakening/text/LineBreaker.java),
[AC_ChatMessage](../../src/main/java/dev/adventurecraft/awakening/common/AC_ChatMessage.java) and
`renderChat` in
[MixinInGameHud](../../src/main/java/dev/adventurecraft/awakening/mixin/client/gui/MixinInGameHud.java).

## Later, each its own change

- **Bold, italic, strikethrough** in
  [TextRendererState](../../src/main/java/dev/adventurecraft/awakening/common/TextRendererState.java).
  `StyleSchema.DRAWN` must keep them too, as it does underlines. Bold changes the width, so
  [TextMeasurer](../../src/main/java/dev/adventurecraft/awakening/text/TextMeasurer.java) needs the span's
  style.
- **ExceptionNode over several lines,** with its causes and stack frames.
  [ExceptionNode](../../src/main/java/dev/adventurecraft/awakening/dom/ExceptionNode.java) shows only the
  throwable's `toString()`; the chat log already prints the traces (`logChatMessage` in MixinInGameHud).
  Chat, `getString` and the log all get what `display` writes, so showing more in chat alone needs a design.
- **Stack trace of an exception on hover.** Asked for by the user, 2026-12-29. A script error is an
  [EcmaErrorNode](../../src/main/java/dev/adventurecraft/awakening/js/EcmaErrorNode.java), which extends
  ExceptionNode so that it can override what hovering shows: the calls between scripts, from
  `RhinoException.getScriptStackTrace()`. For a script that runs inside others, it also has the calls in those, and
  for an error in a promise, `stackTrace()` has where it was made. The log of chat shows the same, and for `/eval`
  Rhino's `printStackTrace`, with these calls in between the frames of Java. Chat has no hit testing yet;
  [chat-snbt-copy.md](chat-snbt-copy.md) plans it, with a hover node drawn in a tooltip.
  - **Colors for the trace,** so that the calls between scripts stand out from the frames of Java. Idea of the user,
    2026-12-31. The trace is plain text now, so the node has to write it in pieces. The log could show the colors as
    well, as `AnsiFormatter` already writes those of the message.

## Not planned

- **Bidi and shaping.** The font has no letters of an RTL script ([font-coverage.md](font-coverage.md)). If
  that changes, reorder per line at draw time; the layout stays in logical order.

## Decisions

- **Scope of `§` codes.** Inside a node, a code holds until the end of its text run, as in modern vanilla.
  `addMessage(String)` makes one text node, so there it holds until `§r` or the end of the string, and
  the chat log can keep the codes in its text. As in
  vanilla b1.7.3 and AdventureCraft, a code that isn't one of the 16 colors turns the text white (`§k`–`§o`
  too); `§r` (lowercase only) is our addition. Bold and the like come from node styles only.
- **One immutable style per span, like vanilla's `Style`,** but stored in a `StyleBatch`: one typed column per property that
  its `StyleSchema` lists, so color, shadow and flags aren't hard-coded.
  Spans keep values, not a snapshot of the `StyleStack`.
