# Types for scripts from TypeScript declarations

Know the parameters and types of JavaScript's own functions, and later give the script API richer types than Java
has.

**Status:** not started. `/eval` shows made-up names for built-ins, such as `at(a0)`, with the count from Rhino.

## Now

- [ScopeInspector](../../src/main/java/dev/adventurecraft/awakening/js/ScopeInspector.java) `.findSignatures` gets
  the script API from Java reflection, functions of scripts from their code, and built-ins from
  [RhinoInternals](../../src/main/java/org/mozilla/javascript/RhinoInternals.java) `.getParameterNames`.
- Reflection can't help with built-ins. Each is a Java method `(Context, Scriptable, Scriptable, Object[] args)`, so
  the names and types of its arguments aren't written down anywhere. Rhino only registers a name and a count.
- The count is that of JavaScript's `length`, without optional and repeated parameters: 2 for `Math.max`, which takes
  any number.

## Built-ins

TypeScript describes them in the `lib.*.d.ts` files of its npm package (Apache 2.0):

```ts
at(index: number): string | undefined;
padStart(targetLength: number, padString?: string): string;
max(...values: number[]): number;
```

A script in `scripts/` could turn them into a small text file for the mod, so that neither the game nor the build
needs TypeScript. To keep in mind:

- Only the functions that Rhino has: 454 in 1.9.1, counted by walking the global scope. A test should compare the
  file with Rhino, so that an update of Rhino shows what is missing.
- Overloads, generics and callbacks need simpler text to fit in a hint.
- The file needs the notice of the license.
- The file needs the full names, such as `String.prototype.at` and `Array.of`, to tell functions of a value from those
  of the type itself.
- The result types would also give suggestions after calls that `SafeEvaluator` doesn't run, such as `arr.map(f).`.

## Show `.prototype.` in hints

A hint says `String.at(a0)`, which reads like a function of `String` itself. `String.prototype.at(a0)` would be the
exact name, as on MDN, and can be typed as it is. It is left out for now (2026-12-29):

- The call that is being typed is right below, so it shows whether the function is one of a value.
- It makes each hint 10 chars longer.
- It doesn't fit the script API, whose methods are from Java and have no prototype.

It would help more where a function is shown without a call, such as in a list of all functions.

## Script API

Declarations of our own could say what Java's types can't, for example:

- what is in an `Object[]`, which the API returns because scripts can't use a `double[]`
- which strings a parameter takes, such as the names of entities
- the parameters of callbacks, and which arguments may be null

Most of a `.d.ts` could be generated from the Java classes, with the richer types written by hand on top. Map makers
could use the same file in an editor such as VS Code, to get completion and checks while writing scripts.
