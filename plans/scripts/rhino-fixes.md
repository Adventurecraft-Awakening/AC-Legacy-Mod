# Fixes for Rhino itself

Bugs of Rhino that our mixins or `CodeTree` work around, and how Rhino could fix them. The User wants to send some of them
upstream (2026-12-31).

**Status:** not started. The User opens the PRs; agents only prepare them in a local checkout, which doesn't exist yet.

A fix only helps after a release and an update of `rhino` in `gradle/libs.versions.toml`; until then the mixins stay. When
updating, the tests in `CodeTreeTest` and `CodeSuggestionTest` tell whether they still fit.

1, 2, 4 and 7 aren't fixed in Rhino's `master` of 2026-12-31. The others weren't looked up there. Easiest first:

1. **`CatchClause.visit` fails on `catch {}`,** as `varName` is null: a null check. Then
   [MixinCatchClause](../../src/main/java/dev/adventurecraft/awakening/mixin/js/MixinCatchClause.java) can go. Found with
   300,000 random snippets, which also showed that the parser doesn't hang on unfinished `switch`, `try` or `class`.
2. **`FunctionNode.visit` skips the default values of parameters.** Visit each after its parameter, from
   `getDefaultParams`, which has pairs of a name and a value. Then
   [MixinFunctionNode](../../src/main/java/dev/adventurecraft/awakening/mixin/js/MixinFunctionNode.java) can go. Those of
   destructured parameters are nowhere in the tree.
3. **`KeywordLiteral` is one char too long** (`true`, `this`), as `ts.tokenEnd` is off. The cause in `TokenStream` isn't
   known yet. Names in errors have the same problem. `CodeTree.endOf` and `findMistakes` work around it. At the end of the
   input, token ends are off as well, which is why `CodeTree.toScannable` adds a line break.
4. **`Parser.propertyAccess` drops what is before a dot without a name,** in IDE mode: as in `keepTargetWithoutName` of
   [MixinParser](../../src/main/java/dev/adventurecraft/awakening/mixin/js/MixinParser.java).
5. **Errors in regular expressions have no position:** as in
   [MixinNativeRegExp](../../src/main/java/dev/adventurecraft/awakening/mixin/js/MixinNativeRegExp.java), or a field in
   the error.
6. **A scanner error at the start of a statement,** such as a string that isn't closed, ends parsing without a node.
   `CodeTree.openText` works around it.
7. **Uncertain:**
   - `AstNode.getAbsolutePosition` climbs to the root. Trees can change, so keeping the position needs care.
   - Recorded comments are parsed as tokens, which breaks expressions with one inside. Others may rely on the comments
     being statements, so that needs an option.
   - Positions are counted in code points, not chars.

Also seen, without a plan to fix them:

- `world.blockID` and the like can be neither read nor written, also in `master`. `MixinJavaMembers` drops them.
- `JSON.stringify` passes a replacer function the Java vector first, which has no `hasOwnProperty`.
