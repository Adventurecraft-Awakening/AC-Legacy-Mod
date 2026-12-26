# Split styled nodes into lines of spans

Draw node styles in chat: colors other than the 16 `§` colors first, then bold and the other flags as
`TextRendererState` learns them. The node is flattened once into one string with styled spans, and
lines are index ranges into it, so no line becomes a node again (unlike modern vanilla's
`StringSplitter`, as remembered; check in a mapped jar).

**Status:** steps 1-3 are done (PR #168). Any RGB color now draws. The items under "Later" remain.

## Done

1. Layout: [TextLayout](../../src/main/java/dev/adventurecraft/awakening/text/TextLayout.java),
   [RunStyleSchema](../../src/main/java/dev/adventurecraft/awakening/text/RunStyleSchema.java) and
   [LegacyFormatter](../../src/main/java/dev/adventurecraft/awakening/chat/LegacyFormatter.java).
2. Line breaker:
   [LineBreaker](../../src/main/java/dev/adventurecraft/awakening/text/LineBreaker.java).
3. Chat: [AC_ChatMessage](../../src/main/java/dev/adventurecraft/awakening/common/AC_ChatMessage.java)
   and `renderChat` in
   [MixinInGameHud](../../src/main/java/dev/adventurecraft/awakening/mixin/client/gui/MixinInGameHud.java).

## Later, each its own change

- **Word wrap** in LineBreaker: remember the last space and break there if there is one. It breaks
  at any char today, which kept the old line breaks.
- **Bold, italic, underline, strikethrough** in
  [TextRendererState](../../src/main/java/dev/adventurecraft/awakening/common/TextRendererState.java).
  Chat's `RUN_SCHEMA` must keep them too. Bold also changes the width, so
  [TextMeasurer](../../src/main/java/dev/adventurecraft/awakening/text/TextMeasurer.java) needs the
  span's style.
- **ExceptionNode over several lines,** with its causes and stack frames.
  [ExceptionNode](../../src/main/java/dev/adventurecraft/awakening/dom/ExceptionNode.java) shows only
  the throwable's `toString()`; the chat log already prints the traces (`logChatMessage` in
  MixinInGameHud). Chat, `getString` and the log all get what `display` writes, so how chat alone
  would show more is not designed.

## Not planned

- **Bidi and shaping.** The font has no letters of an RTL script
  ([font-coverage.md](font-coverage.md)), so there is nothing to reorder. If that changes, reorder
  per line at draw time; the layout stays in logical order.

## Decisions

- **Scope of `§` codes.** Inside a node, a code holds until the end of its text run, as in modern
  vanilla. `addMessage(String)` makes one text node, so there a code holds until `§r` or the end of
  the string, and the chat log can keep the codes in its text. As in vanilla b1.7.3 and
  AdventureCraft, a code that isn't one of the 16 colors turns the text white (`§k`–`§o` too); `§r`
  (lowercase only) is our addition. Bold and the like come from node styles only.
- **One immutable style per span, like vanilla's `Style`,** but stored as packed ints whose layout
  `RunStyleSchema` builds from a property list, so color, shadow and flags aren't hard-coded.
  Spans keep values, not a snapshot of the `StyleStack`.
