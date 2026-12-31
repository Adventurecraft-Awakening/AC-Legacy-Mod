# JavaScript in chat: /eval, suggestions and live results

How chat runs JavaScript and helps to type it, why it is built this way, and what was ruled out.

**Status:** `/eval` is merged (#192). In review: suggestions (#188), the live result (#193), in-game checks (#194) and
mistakes (#199). What is left is at the end.

Code, for a line in the chat box:

- [ChatSuggestions](../../src/main/java/dev/adventurecraft/awakening/client/gui/ChatSuggestions.java): the list, the hint
  and the row of the live result.
- [CodeTree](../../src/main/java/dev/adventurecraft/awakening/js/CodeTree.java): Rhino's syntax tree of the line, for
  [CodeHighlighter](../../src/main/java/dev/adventurecraft/awakening/js/CodeHighlighter.java) (colors) and
  [CodeSite](../../src/main/java/dev/adventurecraft/awakening/js/CodeSite.java) (what is at the cursor).
- [ScopeInspector](../../src/main/java/dev/adventurecraft/awakening/js/ScopeInspector.java): what a name or expression
  stands for, without running it. [SafeEvaluator](../../src/main/java/dev/adventurecraft/awakening/js/SafeEvaluator.java)
  computes values, [ContentsWriter](../../src/main/java/dev/adventurecraft/awakening/js/ContentsWriter.java) shows them.
- [Script](../../src/main/java/dev/adventurecraft/awakening/script/Script.java): runs `/eval`, see
  [running-scripts.md](../scripts/running-scripts.md).

## Decisions of the User

- **Nothing with side effects may run while typing,** so `f().` shows nothing. Calls to Java are known by their declared
  return type. Getters of the script API do run, to show values. `ScriptGetterTest` checks that their own code only reads
  and calls other getters. A version of 363 lines that followed all calls found no writes that matter, and was too large
  for what it checks (2026-12-29).
- **Mimic vanilla,** and `/eval` instead of a prefix such as `=`. The keys of the list are from the bytecode of 26.4.1;
  only the scrollbar is ours. After recalling a line, the list stays closed, so Up goes on through the history.
- **Text without a command never runs as code,** and chat can be opened at all times, with F10: maps may use T, and F1
  and F4 are taken. Lines of code in old chat history need `/eval ` in front now (2026-12-28).
  - Ruled out: T in every mode, except where a script bound it with `bindKey`. Scripts that use `bindAllKeyScript` or
    `isKeyDown` can't be told apart, so chat would still open on top of them.
- **A background thread** reads the line, matches and sorts. Live objects are read on the main thread, as Rhino's scopes
  aren't thread-safe. Parsing and coloring run at once: about 1.5 µs for 59 chars once warm, so a thread would save
  nothing and show old colors. The thread isn't a must (2026-12-30), but removing it (-106 lines) was ruled out. Rhino has
  no async of its own to replace it: 1.9.1 lacks `async` and `await`, and callbacks of promises run on the thread of the
  `Context`.
- **"(+1)"** for more overloads, without the word.
- **Colors of types,** in [TypeLabel](../../src/main/java/dev/adventurecraft/awakening/js/TypeLabel.java): classes
  #78DC64, interfaces #E4E158, closures #C396FF, primitives of Java and JavaScript #60D0C0, and `void` like `undefined`.
  The script API goes without its `Script` prefix, which the package decides. In a hint, the types of the other parameters
  are darker (2026-12-29).
  - Ruled out: deciding by `ScopeTransient` and `ScopePersistent`, as they are about saving and several API classes have
    neither.
- **Only errors of `/eval` are logged with the frames of Java,** others at the trace level.

## Results of /eval

- **Vectors** (the User's design, 2026-12-29): `{x: 1, y: 2.5, z: 3} Vec3@1a2b3c`, for every `ScopePersistent`. The hash
  of `player.position` changes with each look, as the getter makes a new Vec3. There is no `toString`, so `'' + vec` is
  still the class name and hash.
- **Long ones** show 128 items per array or object, then `<...>`, and start no item after 2000 chars. All brackets are
  closed.
- A result in chat is a `TextLayout`, so it stays as it was when the code ran.
- Measured for 128 numbers: 288 kB allocated before, 28 kB now.

## Live result

- Operators and functions only get plain values, or they could run a `valueOf` or `toString` of a script. `undefined`
  isn't shown. The row is kept free also while chat is closed, so that the messages don't jump.
- **Left out on purpose:** functions of scripts, methods of the script API, regular expressions (matching changes
  `RegExp.$1` and `lastIndex`), BigInt, `repeat`, `padStart`, `padEnd` and `replaceAll` (huge results), and `split`,
  `replace` and the `slice` of arrays, which look up functions that a script can replace. Computing those three in Java
  would bring them back.
- **Sound:** 212,764 generated expressions had no wrong result.
- **Ruled out by the User:** letting Rhino run the typed expression instead of `SafeEvaluator`, about -40 lines. It would
  allow some syntax only, `Debugger.getFrame` would refuse frames of scripts, and a mixin into eight function classes
  other calls. It shows results for 111,052 instead of 69,700 of those expressions, 14 of them wrong (identity hashes).
  But what the guard forgets runs, instead of showing nothing, and the hook is on every call of every script (not timed).

## Reading the line

`CodeSite` uses Rhino's syntax tree, as the User didn't like parsing by hand. Since 2026-12-30 there are no tokens
either, as the User found `JsToken` heavy: `CodeTree` is parsed once per change.

- **Cost:** 5.0 kB allocated per typed letter of a line of 59 chars, instead of 11.6 kB. Most of it is Rhino's parsing;
  the coloring itself is 200 B.
- **Compared with the tokens:** the same colors in all 56 scripts of a local map. 120 of 10,850 cursor positions differ,
  72 of them inside an operator (`+|+`), where Tab now lists names.
- **Compared with parsing by hand:** 5,186 of 5,218 cursor positions in realistic code are the same, and most others are
  fixes.
- **Wrong ranges for unfinished code:** an open array is 1 char long, `-a` starts at `a`. So the innermost node at the
  cursor can't be trusted. The test `findsTheArgument` has the cases.
- **`world.|(1)` suggests nothing,** as Rhino's scanner reads `.(` as one token, of XML.
- **Pieces of a regular expression** are found with a pattern. Ruled out: Rhino's own parser for them, which has no
  positions, stops at the first error and would need hooks inside its methods.
- **Hints for JavaScript's own functions** have the count from Rhino and made-up names, such as `String.at(a0)`. Real ones
  could come from TypeScript: [typescript-declarations.md](typescript-declarations.md).

The mixins into Rhino (what Rhino itself should fix is in [rhino-fixes.md](../scripts/rhino-fixes.md)):

- **`MixinParser`** keeps `world` in `f(world.`, which Rhino drops, and the token after the dot. It only acts in IDE mode,
  so not on scripts that run. It also records comments without parsing them as tokens, or `world./* a */sp|` would be an
  error.
  - It stays (User, 2026-12-29), though a placeholder name at the cursor is 76 lines less and passed the same tests: it
    fixes Rhino where it is wrong, also for dots elsewhere in the line, as in `f(a., world.|`.
  - Reviewed against the bytecode of 1.9.1: safe. A copy of Rhino's parser with the same change parsed 2 million random
    snippets without a hang, and threw only what `CodeSite.parse` catches.
  - It loses whether a line break came before the token. The User decided not to fix that (about 10 lines): it is rare
    even in an editor with several lines, and no suggestion is known to change.
- **`MixinChainNode`** (the User keeps it, 2026-12-31): Rhino climbs to the root for the position of a node. Operators and
  calls keep theirs, so long chains are fast. Long `a ? b : c` chains aren't: 122 ms for 5,000.
- **`MixinFunctionNode`** visits default values of parameters. Destructured ones, as in `f({a} = b)`, are left out.
- **`MixinJavaMembers`** drops properties such as `world.blockID`, which could be neither read nor written.

## Mistakes

- All have a red line, but only the first a message, as the rest mostly follow from it. Errors at the end of the text are
  left out, as that code is only unfinished.
- No script of the local map has a false one. In random code, only the old XML syntax (`@a`, `a..b`, `a::b`) is marked
  though it compiles.
- Regular expressions are compiled for each typed letter, about 1 µs for 95 chars. `MixinNativeRegExp` keeps the piece
  with the mistake, as the User wanted the exact place; without one, as for an unknown `\k<m>`, all of it is underlined.
  No false one in 15,278 valid random expressions.

## Styled text

- **No nodes for colored text** (User, 2026-12-29): it is written straight into a `LayoutFormatter`. Chat, text boxes and
  suggestions share `TextRendererState.drawText`.
- **`LayoutFormatter` knows nothing of `§` codes.** `LegacyFormatter` turns them into styles as text is appended. Its
  `layout(node, schema, keepCodes)` has a plain boolean, over two methods or an enum (User).
- **`StyleBatch`** holds the styles of a layout like a RecordBatch of Arrow (User): one typed column per property of the
  `StyleSchema`. It is read by row with `get` and `isNull`, and stays one mutable class for now, without the separate
  builder and immutable batch of Rust's Arrow.
- **Rules of the User:** pushing styles must not allocate, rules must not box, and style values must be safe to share
  between threads.
- **Kept, though nothing uses them now** (User): null style values and `NumberNode.ofUnbox`.
- **`AC_EditBox.render`** must set the color and shadow again before the caret, as `drawText` leaves those of the last span.

## Left to do

- **One walk over the tree** for `SafeEvaluator.valueOf` and `ScopeInspector.resolveType`, which know the same nodes.
  `resolve` evaluates the inner ones again at each level. Offered to the User, not answered.
- **Suffixes for the items of byte and long arrays** in chat, `[L; 1L, 2L]`, as vanilla has? Two lines, only looks. Not
  answered.
- Show the message of the mistake at the cursor instead of always the first one.
- Reuse one `LayoutFormatter` for the line in the box: building its `TextLayout` is about 1.5 kB per typed letter.
- Add `ConditionalExpression` to `MixinChainNode`.
- After a mistake, the rest of the statement has few colors, such as the 2 in `1 # 2`, as Rhino skips it.
- The live result only updates when the text changes, so one like the world time goes stale.
- A click while new suggestions are on the way does nothing, so it has to be repeated.
- `§0` is black on black in text boxes.
- The backtick can't be typed in chat, as it isn't in font.txt. So there are no template strings.

**Left on purpose:** a getter in place of the global `Array` runs for `[1, 2]`, as only odd maps get there. Rhino prints
traces to stderr for some nonsense (`Kit.codeBug`). `resolveCall` doesn't assume the first overload (User, 2026-12-31).
