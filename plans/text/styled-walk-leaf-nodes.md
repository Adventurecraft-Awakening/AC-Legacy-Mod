# Hand leaf nodes to the styled walk

Do this when `ExceptionNode` starts drawing its causes and stack frames in chat.

**Status:** "Drive node walks from the node and format text through a style stack" has
since replaced the styled walk with `display(Formatter)`, where a leaf already draws itself,
so the "Now" section below is out of date.

## Now

`Node` has two walks (`dom/Node.java`):

- `visit(NodeConsumer)` follows the **structure**. It calls the consumer with every node, each
  before the nodes it holds. A `RepeatNode` gives its content once, and a `LocaleNode` gives its
  arguments as passed. `MixinInGameHud.logChatMessage` uses it to find `ExceptionNode`s.
- `visit(StyledConsumer, Style)` follows the **rendered text**. It calls the consumer with
  `(String, Style)` for each piece of text. A `RepeatNode` gives its text N times, and a
  `LocaleNode` gives the pieces of the current language's template. `getString` and the chat
  log's colours use it.

The two walks go through different trees, so they stay separate even if both hand over nodes.

## Change

Make `StyledVisitor.accept` take `(Node leaf, Style style)`, where `leaf` is a node that holds
no others: `TextNode`, `NumberNode`, `ExceptionNode`. Chat rendering can then draw an
`ExceptionNode` its own way, for example over several lines with its causes, while plain text
stays as it is.

- **Leaves need a way to give their text.** Calling `leaf.getString()` from the consumer would
  recurse, because `getString` is built on this walk. Add a method that only leaves implement,
  for example `appendText(StringBuilder)` or `String text()`. This brings back roughly the
  per-leaf overrides that `Visitor` lost in "Visit nodes rather than their text with
  NodeConsumer".
- **`getString` and the chat log** switch to that method. Their output must not change. Check
  each leaf type, and that a `RepeatNode` still repeats its text.
- **Size guess:** 30–60 lines across the three leaf types, `Node`, and two callers.

## Not before

No caller needs nodes from the styled walk today. Until the `ExceptionNode` rendering exists,
this only adds a method.
