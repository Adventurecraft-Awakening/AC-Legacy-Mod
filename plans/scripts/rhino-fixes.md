# Fixes for Rhino itself

Bugs of Rhino that our mixins or `CodeTree` work around, and how Rhino could fix them. The User wants to send some of them
upstream (2026-12-31).

**Status:** 1, 2 and 4 are prepared (2026-12-31) as one PR (User), a commit each on the branch `syntax-tree-fixes` of a local
checkout, `../rhino`. The User opens it. Of `./gradlew check`, with test262, only `MathCosTest` and `MathExpTest` fail, as on
`master`.

A fix only helps after a release and an update of `rhino` in `gradle/libs.versions.toml`; until then the mixins stay. When
updating, the tests in `CodeTreeTest` and `CodeSuggestionTest` tell whether they still fit.

Of these, only 3 is fixed in Rhino's `master` of 2026-12-30. Easiest first:

1. **`CatchClause.visit` fails on `catch {}`,** as `varName` is null: a null check. Then
   [MixinCatchClause](../../src/main/java/dev/adventurecraft/awakening/mixin/js/MixinCatchClause.java) can go. Found with
   300,000 random snippets, which also showed that the parser doesn't hang on unfinished `switch`, `try` or `class`.
   The branch fixes `CatchClause.toSource` too, which failed in the same way.
2. **`FunctionNode.visit` skips the default values of parameters.** Visit each after its parameter, from
   `getDefaultParams`, which has pairs of a name and a value. Then
   [MixinFunctionNode](../../src/main/java/dev/adventurecraft/awakening/mixin/js/MixinFunctionNode.java) can go. Those of
   destructured parameters are nowhere in the tree.
   - The values had no parent, so `AstRoot.checkParentLinks` would fail once they are visited. The branch sets it, and adds a
     check in `CodeGenUtils` and `IRFactory`, which took a missing parent as the sign of a default value.
   - Only changing `visit`, as our mixin does, is smaller, but leaves `checkParentLinks` failing.
3. **`KeywordLiteral` is one char too long** (`true`, `this`), as `ts.tokenEnd` is off. The scanner saved the end of a
   word before stepping back over the char after it. Fixed in `master` by #2414, but not in 1.9.3 or the branch for 1.9.4.
   Names in errors have the same problem. `CodeTree.endOf` and `findMistakes` work around it. At the end of the
   input, token ends are off as well, also in `master`, which is why `CodeTree.toScannable` adds a line break.
4. **`Parser.propertyAccess` drops what is before a dot without a name,** in IDE mode: as in `keepTargetWithoutName` of
   [MixinParser](../../src/main/java/dev/adventurecraft/awakening/mixin/js/MixinParser.java). Part of Rhino's open issue #1825.
   The empty name is right after the dot there, and at the next token in our mixin, so run `CodeSuggestionTest` when updating.
5. **Errors in regular expressions have no position:** as in
   [MixinNativeRegExp](../../src/main/java/dev/adventurecraft/awakening/mixin/js/MixinNativeRegExp.java), or a field in
   the error. The line and column of an error mean the script elsewhere, so a field is cleaner, but new API: ask upstream first.
6. **A scanner error at the start of a statement,** such as a string that isn't closed, ends parsing without a node.
   `CodeTree.openText` works around it. In IDE mode, `parse()`, `statements()` and the loop for function bodies could go on, as
   `statement()` makes an `ErrorNode` of it (a guess: 5 to 10 lines, plus a check that it can't loop forever).
7. **Uncertain:**
   - `AstNode.getAbsolutePosition` climbs to the root. Trees can change, so keeping the position needs care.
   - Recorded comments are parsed as tokens, which breaks expressions with one inside. Others may rely on the comments
     being statements, so that needs an option.
   - Positions are counted in code points, not chars.

Also seen, without a plan to fix them:

- `world.blockID` and the like can be neither read nor written, also in `master`. `MixinJavaMembers` drops them.
- `JSON.stringify` passes a replacer function the Java vector first, which has no `hasOwnProperty`.
