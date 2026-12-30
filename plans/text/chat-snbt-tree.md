# Collapse SNBT and JSON in chat

Requested by the user, 2026-12-29:

- SNBT in chat is a tree that can be clicked: each object and list has a button that expands or collapses it.
- There is a JSON node that can be collapsed the same way.

**Status:** not started. It needs clicks in chat, which are steps 2 to 4 of [chat-snbt-copy.md](chat-snbt-copy.md).

## Now

- `/data get` in [DataCommand](../../src/main/java/dev/adventurecraft/awakening/commands/DataCommand.java) prints a tag
  on one line, wrapped to the width of chat.
  [NodeBuilderTagVisitor](../../src/main/java/dev/adventurecraft/awakening/nbt/NodeBuilderTagVisitor.java) builds all
  of its nodes at once.
- Chat can't scroll. Of a message that is too tall, `renderChat` in
  [MixinInGameHud](../../src/main/java/dev/adventurecraft/awakening/mixin/client/gui/MixinInGameHud.java) shows only
  the last lines, so the start of a large tree, with its button, would be out of reach.
- [AC_ChatMessage](../../src/main/java/dev/adventurecraft/awakening/common/AC_ChatMessage.java) lays out its text again
  if its content is a `MutableNode` that changed, but doesn't notice one that is nested in the content.

## What vanilla does

From the bytecode of 26.4.1 (`TextComponentTagVisitor`). It has no tree: `/data get` prints everything on one line,
and nothing in it can be clicked. It shortens by structure, not by chars, and always closes the brackets:

- **Arrays of bytes, ints and longs:** 128 items, then a gray `<...>`, then `]`.
- **Deeper than 64 levels:** `[<...>]` or `{<...>}`.
- **Lists are never cut,** which looks like a mistake. The limit of 128 is there, but only for lists that get a line per
  item, and `shouldWrapListElements` returns false for those of 8 items and more, so they go on one line without a limit.
- **Objects and strings** have no limit either, and there is none for the whole text.

NodeBuilderTagVisitor is a port of it that wraps long lists, so it does cut them after 128 items. Objects and strings
have no limit there.

## Design (proposed, not yet discussed)

1. **A node that folds,** with what it shows, whether it is expanded, and a button. Collapsed, it shows for example
   `[+] {12 entries}`; expanded, `[-] {`, one child per line, indented, and `}`. `+` and `-` are in the font, arrows
   aren't.
2. **Build children when they are first shown.** DataCommand saves the entity or block into a new tag, so the node can
   keep it without seeing later changes. A long list then costs nothing until it is expanded.
3. **Limit the children too,** also of objects: 128, then a button that shows the next 128.
4. **Clicking** sets the state of the node and lays out only its message again. The button is a click action in the
   layout, as for copying. A nested change must reach the message: give the message one revision that all of its nodes
   raise.
5. **Scrolling chat,** as a change of its own before this one. It is useful without the tree as well.

### SNBT and JSON

One folding node for both, so that buttons, limits and lines are written once. What differs goes behind a small
interface: the brackets, the number of children, and the key and value of the child at an index.

- **SNBT** reads a `Tag`, and takes the text of single values from NodeBuilderTagVisitor.
- **JSON** is new: nothing in the mod shows JSON yet.
  [JsonEscape](../../src/main/java/dev/adventurecraft/awakening/text/JsonEscape.java) can escape its strings.

Results of `/eval` look much like JSON and could use the JSON node. `ScopeInspector.ContentsWriter` writes them today. Two
things to solve there:

- They show more than JSON has: `undefined`, `getter`, functions, and types such as `Vec3`.
- Their values can change after they were shown, unlike a saved tag, so they must be copied first or read when they are
  expanded.

## Open questions

- What does the JSON node show: results of `/eval`, JSON text that a script prints, or both? It decides whether the node
  reads JavaScript objects or parsed JSON.
- What is expanded at first? Suggested: the outermost level, with everything below it collapsed.
- Small ones, such as a position of three numbers: always on one line without a button? Suggested: yes, for lists of
  numbers with fewer than 8 items, vanilla's threshold.
- Messages grow upward from the bottom, so expanding moves the button away from the mouse. Keep the clicked line in
  place by scrolling?
- The chat log: the whole tag, or what is shown at first? Suggested: the whole tag, as the log can't be clicked.
