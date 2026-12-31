# JavaScript strings, numbers and booleans from the script API

Give scripts real JavaScript values where the API returns a `String`, `Boolean` or number object, so that
`npc.name === "Bob"` works. Maps keep what they have, unless their author turns it on.

**Status:** designed, not started. A prototype of the wrap factory works outside the game with Rhino 1.9.3.

Decided (User, 2026-12-31):

- **A game rule, off in every map,** new ones too, like `extended_script_persistence`. Authors opt in.
- **One rule for all of it,** `javascript_primitives`: strings, numbers and booleans, also those from `getTag`.

## Now

Rhino wraps these values in Java objects (`WrapFactory.isJavaPrimitiveWrap`, on by default). With `s` as `"Bob"` from the API:

| Expression | Now | As JavaScript |
|---|---|---|
| `s === "Bob"` | false | true |
| `switch (s) { case "Bob": }` | no match | match |
| `["Bob"].indexOf(s)` | -1 | 0 |
| `s.length` | a function | 3 |
| `s.charAt(0)` | 66 | `"B"` |
| `s.replace(/o/g, "a")` | error: ambiguous | `"Bab"` |
| `if (s)` with an empty string | runs | doesn't run |
| `if (entity.getTag("x"))` with `false` or `0` | runs | doesn't run |

`==`, `+`, `s in object` and `object[s]` work either way, which likely hides the problem.

- **Not new:** 97 expressions gave the same with Rhino 1.7R2 and 1.9.3, but for three: `includes` and `JSON` are new, and
  `getTag("x") + 1` adds instead of making the text `2.51`. The first commits of the port used 1.7R2 and no wrap setting. That the
  original AC did too is a guess.
- **What is affected:** methods and fields of type `String`, such as `getName`, `getClassType`, `texture` and `text`; `Object` results
  of `getTag`, `setTag` and `runScript`; elements of `String[]` and `Object[]`. Results of type `int`, `double` or `boolean` are
  JavaScript values already.

## Why a rule

Some Java methods have the same name in JavaScript but do something else, so old scripts would go wrong without an error:

| Expression | Now | As JavaScript |
|---|---|---|
| `"a.b.a".replace("a", "x")` | `x.b.x`, all of them | `x.b.a`, only the first |
| `"a.b.a".replaceAll(".", "x")` | `xxxxx`, a regex | `axbxa` |
| `"a.b".split(".").length` | 0, a regex | 2 |
| `"a,b,,".split(",").length` | 2 | 4 |
| `"abc".substring(5)` | error | empty |
| `s.charAt(0) == 66` | true | false |
| `getTag("x").toString()` with 2 | `2.0` | `2` |

Others are missing, and fail with an error:

- **Strings:** `length()`, `isEmpty`, `isBlank`, `contains`, `matches`, `compareTo`, `replaceFirst`, `strip`, `hashCode`, `getClass` and
  rarer ones. `equals` and `equalsIgnoreCase` exist, as Rhino has them for its own strings.
- **Numbers and booleans:** `intValue`, `doubleValue`, `booleanValue`, `equals`, `compareTo`.

None of the 56 scripts of "Spawned", the only map at hand, depends on any of this. That is too few to say that no map does.

## Design

- **Rule:** `register("ac:javascript_primitives", false)` in
  [GameRules](../../src/main/java/dev/adventurecraft/awakening/world/GameRules.java). It needs no old value, as it is off everywhere.
- **Wrap factory:** `Script` gives its `Context` a `WrapFactory` that overrides `wrap(Context, Scriptable, Object, TypeInfo)`. With the
  rule on, it returns `toString()` of a `CharSequence`, and a `Number` or `Boolean` as it is; anything else goes to `super`. Methods,
  fields and array elements all go through there. Contexts that load scripts only compile, so they don't need it.
- **Not `setJavaPrimitiveWrap(false)`:** that still wraps a `ConsString`, which is what Rhino makes of `"a" + b`. A script that ends in
  one would give `runScript` an object again.
- **The rule can change at any time,** like that of [ScopeTag](../../src/main/java/dev/adventurecraft/awakening/script/ScopeTag.java),
  so pass it as a `BooleanSupplier` too. Values that are in variables already stay as they are until they are read again.
- **Cost:** a lookup of the rule for each wrapped object. If that shows, keep the `BoolRule` instead of finding it each time. With the
  rule on, strings save their wrapper, about 15 ns each (bench of 2026-12-31, M4 Pro).

## Effects elsewhere

- **Saved variables:** `ScopeTag` saves plain strings, numbers and booleans always, but wrapped ones only with
  `extended_script_persistence`. With this rule on, `var name = npc.name` is saved in either case. A script that checks whether
  the variable is missing after loading would notice, but only in a map whose author turned the rule on.
- **Suggestions in chat:** [ScopeInspector](../../src/main/java/dev/adventurecraft/awakening/js/ScopeInspector.java) `.toObject` wraps an
  empty Java string to list the members of a `String` that it doesn't know yet. It should use `wrap` and then `Context.toObject`,
  which gives the methods that fit the rule. The same goes for `Boolean` and number objects.
- **`SafeEvaluator`** handles both kinds already, by reading. Check live results with the rule on and off.

## Steps

1. The rule and the wrap factory, in a PR of their own, after the update to Rhino 1.9.3.
2. One short unit test next to `ScriptArrayAccessTest`: `typeof` of a string, an element of `Object[]` and a `ConsString`, with the rule off
   and on. This breaks quietly, for example when Rhino changes which `wrap` it calls.
3. Suggestions, see `ScopeInspector` above.
4. Check in the game, in one start: a map with the rule off, then switched on, and after a reload.
5. Describe the rule in the wiki and the changelog, with the tables above, so that authors know what to look for before they switch.

## Left out at first

With the rule off, scripts need no help. These would only make it easier to switch a map:

- **The missing Java methods,** added to `String.prototype`, `Number.prototype` and `Boolean.prototype` so that loops don't list them. They
  can't fix those that do something else, so they are no replacement for the rule.
- **`s.length()`:** a prototype can't have it, as `length` is a number. Rhino looks up a call in `ScriptRuntime.getPropAndThisHelper`, apart
  from reading a property, so a mixin there could return a function for `length` of a string and leave `s.length` alone. Not tried. It
  runs for every method call of every script.

## Open question

- Do other old maps use `.length()`, `.charAt(`, `.replace(` or `.split(` on text from the API? Searching more of them would show
  whether the helpers above are worth it.
