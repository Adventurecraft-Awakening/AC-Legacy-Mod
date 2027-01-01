# JavaScript in chat: /eval, suggestions and live results

How chat runs JavaScript and helps to type it, why it is built this way, and what was ruled out.

**Status:** merged on 2026-12-31: `/eval` (#192), suggestions (#188), overloads (#201), the live result (#193), in-game checks
(#194) and mistakes (#199). What is left is at the end.

Code, for a line in the chat box:

- [ChatSuggestions](../../src/main/java/dev/adventurecraft/awakening/client/gui/ChatSuggestions.java): the list, the hint
  and the row of the live result.
- [CallHint](../../src/main/java/dev/adventurecraft/awakening/client/gui/CallHint.java): which overload the hint shows.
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
  the scrollbar, the panel and the mouse are ours. After recalling a line, the list stays closed, so Up goes on through
  the history.
- **Text without a command never runs as code,** and chat can be opened at all times, with F10: maps may use T, and F1
  and F4 are taken. Lines of code in old chat history need `/eval ` in front now (2026-12-28).
  - Ruled out: T in every mode, except where a script bound it with `bindKey`. Scripts that use `bindAllKeyScript` or
    `isKeyDown` can't be told apart, so chat would still open on top of them.
- **A background thread** reads the line, matches and sorts. Live objects are read on the main thread, as Rhino's scopes
  aren't thread-safe. Parsing and coloring run at once: about 1.5 µs for 59 chars once warm, so a thread would save
  nothing and show old colors. The thread isn't a must (2026-12-30), but removing it (-106 lines) was ruled out. Rhino has
  no async of its own to replace it: 1.9.1 lacks `async` and `await`, and callbacks of promises run on the thread of the
  `Context`.
- **The backtick can be typed anywhere, except on servers** (User, 2027-01-01), as vanilla's `font.txt` lacks it. Servers have no
  `/eval` that needs it. Pasting isn't checked for it.
- **"(+1)"** for more overloads, without the word.
- **Colors of types,** in [TypeLabel](../../src/main/java/dev/adventurecraft/awakening/js/TypeLabel.java): classes
  #78DC64, interfaces #E4E158, closures #C396FF, primitives of Java and JavaScript #60D0C0, and `void` like `undefined`.
  The script API goes without its `Script` prefix, which the package decides. In a hint, the types of the other parameters
  are darker (2026-12-29).
  - Ruled out: deciding by `ScopeTransient` and `ScopePersistent`, as they are about saving and several API classes have
    neither.
- **Only errors of `/eval` are logged with the frames of Java,** others at the trace level.

## Overloads and the list

Made like Monaco, the editor of VS Code (User, 2026-12-31), read in the source of VS Code 1.151.1.

- **The hint shows one overload at a time,** with a counter. Up and Down select another, and it stays until another call
  is typed, even one inside of the same call. The first one shown is the first with enough parameters. Matching the types
  of the arguments, as TypeScript does, is left for later.
- **A panel above the list** has all overloads of the selected row, as the User wants to see them before typing the call.
  - It was beside the list at first, where long signatures wrapped a lot and it jumped between two places.
  - Ruled out: opening the selected row in place, or making the list shorter for the panel. Both move or cover rows, so the
    mouse is over another one each time it selects one.
  - It scrolls with the mouse only. The User wants no free keys taken for it.
- **Only a click selects,** unlike in vanilla. Hovering selected other rows on the way to the panel.
- **Names match from the start of a word.** Monaco also matches letters that aren't next to each other.
- **What a constructor is:** a class of Java, a built-in with a prototype, or a function of a script whose prototype was
  changed. Ruled out: going by an uppercase first letter (User: too hacky). A function that only sets fields of `this`
  shows as `ƒ`, as nothing marks it. None of the 56 local scripts has a constructor.
- **Descriptions of the script API** could be shown in the panel and the hint. Only 2 of about 430 methods have any. As
  Javadoc, the generator of the wiki could use them too.
- About 60 methods of the script API have parameters named `var1`, which show without a name.

## Results of /eval

- **Vectors** (the User's design, 2026-12-29): `Vec3 {x: 1, y: 2.5, z: 3}`, for every `ScopePersistent`. The type was last
  until the User saw it cut off (2026-12-31); Chromium has it first, too. Inside an object or array only the fields are
  shown (User).
  - Ruled out (User): a hash after the type, to tell equal vectors apart. It was wide, and that of `player.position` changed
    with each look, as the getter makes a new Vec3. `===` tells whether two are the same.
  - There is no `toString`, so `'' + vec` is still the class name and hash.
- **Numbers inside objects and arrays are rounded** to 3 decimals, as in the live result, since all digits were too verbose
  (User). A number on its own is exact, so `/eval player.position.x` shows all digits.
- **An object inside itself** shows as `[Circular]` (User). One that is only there twice is written twice.
- **Long ones** show 128 items per array or object, then `<...>`, and start no item after 2000 chars. All brackets are
  closed.
- A result in chat is a `TextLayout`, so it stays as it was when the code ran.
- Measured for 128 numbers: 288 kB allocated before, 28 kB now.

## Live result

- Operators and functions only get plain values, or they could run a `valueOf` or `toString` of a script. `undefined`
  isn't shown. The row is kept free also while chat is closed, so that the messages don't jump.
- **Getters of the script API also run when called** (User, 2026-12-31), as `player.getPosition()` is the method that
  `player.position` runs. A getter is what Rhino holds as one in a `BeanProperty`, so the methods themselves are compared.
  Ruled out (User: hacky): finding the property by the name of the method, or a name check of our own.
- **Left out on purpose:** functions of scripts, other methods of the script API, regular expressions (matching changes
  `RegExp.$1` and `lastIndex`), BigInt, `repeat`, `padStart`, `padEnd` and `replaceAll` (huge results), and `split`,
  `replace` and the `slice` of arrays, which look up functions that a script can replace. Computing those three in Java
  would bring them back.
- **Sound:** 212,764 generated expressions had no wrong result.
- **Ruled out by the User, but open again** (2027-01-01): letting Rhino run the typed expression instead of
  `SafeEvaluator`, about -40 lines. It would allow some syntax only, `Debugger.getFrame` would refuse frames of scripts, and
  a mixin into eight function classes other calls. It shows results for 111,052 instead of 69,700 of those expressions, 14 of them wrong (identity hashes).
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
- **`MixinFunctionNode`** visits default values of parameters, and gives them a parent, without which their position is wrong in
  an object at the start of the line. Destructured ones, as in `f({a} = b)`, are left out.
- **`MixinJavaMembers`** drops properties such as `world.blockID`, which could be neither read nor written.

## Mistakes

- All have a red line. The message is for the one at the cursor, or else for the first, as the rest mostly follow from it.
  Errors at the end of the text are left out, as that code is only unfinished.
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

## Colors

- **Names are colored by what they stand for** (User, 2026-12-31), not only by syntax.
  - **Keys of objects** have `CodeColors.PROPERTY`, as in results. An object at the start of the line is parsed as one, as
    `/eval` reads it, or its keys would be labels of a block to Rhino. A block that is finished stays a block, and `{a = 1` is
    never an object, as Rhino has no node for it. If the line isn't finished, or wrong as both,
    `CodeTree` takes the one whose first mistake comes later. So `{a: 1, b: 2) }` is marked at the `)`, not at a `:`.
  - **`ScopeInspector.colorOf`** looks up all other names, also members, with what the list uses. So types have the colors
    of `TypeLabel` in both, and `Vec3` is green in the text now, not yellow. It runs no more than the list and the live
    result do: getters of the script API, but no functions or getters of scripts.
  - **Plain on purpose:** unknown names, so that they don't look like mistakes, and variables of scripts. A name that isn't
    known but is called still has the color of functions, by syntax.
  - **Built-in names have the color of their value** (User): `NaN` that of numbers, `undefined` that of keywords. Those that
    aren't constructors, such as `Math` and `JSON`, have the yellow of interfaces, as in some IDEs. Ruled out: the yellow of
    the game's objects, as it stands for what the game gives to scripts.
  - **Members by how they are stored** (User): those with a getter or setter have the blue of functions, also when only a
    script could tell their value. Constants, such as `Math.PI`, are pink, #FFB8CA from the User's editor. So nearly all
    properties of the script API are blue, and fields and keys have `CodeColors.PROPERTY`.
  - **The game's objects are a light yellow** (User), to tell them from the yellow of interfaces.
  - **Strings are orange, properties a pale aqua** (User). #55FFFF was too vibrant, #C4ECF6 too white. Numbers had the
    orange before and are pale green now, a first pick. The text of NBT uses the same constants (User), and only its suffixes stay red.
  - **`Math` and the like show `{43 members}`** in the list (User), as `{Math}` only repeated the name. Other objects show
    their type without braces, like those of Java: `Map` for a `new Map()`.
  - **Local names of functions** are known from the tree: a parameter `world` isn't the `world` of the game. This also
    fixed the list, which had the members of the wrong one.
  - **Cost** per typed letter, parsing included, measured with a stand-in for the script API
    (2027-01-01): 2.5 µs instead of 1.7 without looking up names for a line of 59 chars with 2 members, 2.9 instead of 1.4
    for one of mostly members, and 3.0 instead of 2.2 for an object. Each member is worked out from the start of its chain
    again, so long chains cost the most.
  - The names in the list have the same colors as in the text (User), also commands and their arguments.
- **Commands are colored by their parts:** `ChatSuggestions.writeCommand` goes over the nodes of Brigadier's parse result,
  the same one that tells where code starts.
  - The words of a command, such as `/undostack clear`, have `CodeColors.COMMAND`, the blue of functions, as both are
    called. The slash belongs to the first one.
  - Arguments have the color of their value, as in code: numbers green, `true` purple, text orange. Others, such as the
    path of `/data`, look like properties. Not taken: a color for each position, as in vanilla, since a color would
    then mean something else than in `/eval`. All are first picks, not decided by the User.
  - What Brigadier can't read stays plain, such as the `many` in `/health many`. Vanilla makes it red.
- **`§` codes** have their color in messages and commands, and are suggested after a `§` (User, 2027-01-01), also in code. The list has
  the 16 colors and `§r`. Bold and the like are left out, as text can't set them: any other code means white. In code, they
  only get their color once it runs.
  - **Not on servers** (User, 2027-01-01): vanilla disconnects players who send a char that `font.txt` lacks ("Illegal characters
    in chat"). There a `§` can't be typed in chat, and is dropped from pasted or recalled text when it is sent.
    For the same reason, the box stops at 100 chars there, as vanilla's does.
  - **To do: tell vanilla servers and servers with AdventureCraft apart** (User, 2027-01-01). These limits are for vanilla servers,
    which matter little; one with the mod could take all chars and longer messages. `ChatSuggestions.isOnVanillaServer` is the
    place for it, and counts every server as vanilla for now.
- **Distant future: a screen with a multi-line code editor and debugger** (User), which could use the same colors. So keep
  `CodeHighlighter` free of chat: it takes a tree, a lookup and a `Formatter` now. Open: a script file has local variables
  and functions that aren't running, so their names can only be known from the tree, not from live values.

## Left to do

- **Copy a result as JSON with a click** (User, 2026-12-31): see [chat-snbt-copy.md](chat-snbt-copy.md).
- **One walk over the tree** for `SafeEvaluator.valueOf` and `ScopeInspector.resolveType`, which know the same nodes.
  `resolve` evaluates the inner ones again at each level. The User wants to try Rhino instead of
  `SafeEvaluator` after 0.7.0 (2027-01-01), which would leave nothing to merge.
- Reuse one `LayoutFormatter` for the line in the box: building its `TextLayout` is about 1.5 kB per typed letter.
- Add `ConditionalExpression` to `MixinChainNode`.
- After a mistake, the rest of the statement has few colors, such as the 2 in `1 # 2`, as Rhino skips it.
- The live result only updates when the text changes, so one like the world time goes stale.
- A click while new suggestions are on the way does nothing, so it has to be repeated.
- `§0` is black on black in text boxes.
- Template strings have no live result, as `SafeEvaluator` doesn't know them.

**Left on purpose:** no suffixes for the items of byte and long arrays, `[L; 1L, 2L]` (User, 2027-01-01).
A getter in place of the global `Array` runs for `[1, 2]`, as only odd maps get there. Rhino prints
traces to stderr for some nonsense (`Kit.codeBug`). `resolveCall` doesn't assume the first overload (User, 2026-12-31).
