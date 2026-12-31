package dev.adventurecraft.awakening.script;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContinuationPending;
import org.mozilla.javascript.LambdaFunction;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.Undefined;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Scripts that run inside others, which Rhino only allows because of MixinContext. */
class NestedScriptTest {

    private Context cx;
    private Scriptable scope;
    private ContinuationPending sleeping;
    private WeakReference<Object> watched;
    private String trace;
    private String javaTrace;

    @BeforeEach
    void setUp() {
        this.cx = new Script.CustomContextFactory().enterContext();
        this.scope = this.cx.initSafeStandardObjects(null, false);
        this.define("sleep", arg -> {
            throw this.cx.captureContinuation();
        });
        this.define("nest", code -> {
            try {
                return this.run((String) code);
            }
            catch (ContinuationPending pending) {
                this.sleeping = pending;
                return null;
            }
            catch (RhinoException ex) {
                this.trace = ex.getMessage() + "\n" + ex.getScriptStackTrace();
                this.javaTrace = ExceptionUtils.getStackTrace(ex);
                return null;
            }
        });
        this.define("nestUncaught", code -> this.run((String) code));
        this.define("watch", object -> {
            this.watched = new WeakReference<>(object);
            return null;
        });
        this.run("var log = '';");
    }

    @AfterEach
    void tearDown() {
        this.cx.close();
    }

    private void define(String name, UnaryOperator<Object> function) {
        ScriptableObject.putProperty(this.scope, name, new LambdaFunction(this.scope, name, 1,
            (cx, scope, thisObj, args) -> function.apply(args.length > 0 ? args[0] : Undefined.instance)));
    }

    private Object run(String code) {
        return this.cx.executeScriptWithContinuations(this.cx.compileString(code, "test", 1, null), this.scope);
    }

    private void resume() {
        this.cx.resumeContinuation(this.sleeping.getContinuation(), this.scope, null);
    }

    @Test
    void aSleepingScriptResumesWithoutTheOuterOne() {
        this.run("log += 'a'; nest(\"(function() { log += 'b'; sleep(); log += 'd'; })()\"); log += 'c';");
        this.resume();
        assertEquals("abcd", this.run("log"));
    }

    @Test
    void aSleepingScriptDoesNotKeepTheOuterOne() {
        this.run("(function() { var local = {}; watch(local); nest('sleep(); 1'); })()");
        for (int i = 0; i < 50 && this.watched.get() != null; i++) {
            System.gc();
        }
        assertNull(this.watched.get());
        this.resume();
    }

    @Test
    void tracesHaveTheOuterScripts() {
        var where = List.of("at test:2", "at test:3 (outer)", "at test:3");
        this.run("var stack;\n\nfunction outer() { nest('\\n nestUncaught(\"nope.x\")'); } outer();");
        var trace = this.trace.lines().map(String::strip).toList();
        assertEquals("at test:1", trace.get(1));
        assertEquals(where, trace.subList(2, trace.size()));
        assertEquals(
            List.of("at script(test:1)", "at script(test:2)", "at script.outer(test:3)", "at script(test:3)"),
            this.javaTrace.lines().map(String::strip).filter(line -> line.startsWith("at script")).toList()
        );

        this.run("\n\nfunction outer() { nest('\\n stack = new Error().stack'); } outer();");
        assertEquals(where, ((String) this.run("stack")).lines().map(String::strip).toList());

        this.run("var o = {};\n\nfunction outer() { nest('function f() { Error.captureStackTrace(o, outer); } f();'); }\nouter();");
        assertEquals("\tat test:4\n", this.run("o.stack"));
        this.run("\n\nfunction outer() { nest('function f() { Error.captureStackTrace(o, f); }\\nf();'); } outer();");
        assertEquals(where, ((String) this.run("o.stack")).lines().map(String::strip).toList());

        this.run("const e = 1;");
        this.run("\nnest('const e = 1;');");
        assertEquals("TypeError: redeclaration of const e. (test#2)\n\tat test:2\n", this.trace);
    }

    @Test
    void strictModeStaysInTheOuterScript() {
        this.run("(function() { 'use strict'; nest(\"Object.freeze({a: 1}).a = 2; log += 'ran';\"); })()");
        assertEquals("ran", this.run("log"));
    }

    /** Rhino can't pause a callback of its own functions. It must say so instead of only pausing the callback. */
    @Test
    void aScriptThatFailsToStartChangesNothing() {
        String repeated = "nest('const c = 1;'); nest('const c = 1;');";
        assertThrows(IllegalStateException.class, () -> this.run(repeated + "[1].forEach(function() { sleep(); });"));
        assertNotNull(this.trace);
    }

    /** As above, for a script that isn't inside another one. */
    @Test
    void aScriptThatFailsToStartChangesNothingLater() {
        this.run("nest(\"sleep(); [1].forEach(function() { sleep(); });\")");
        this.run("const d = 1;");
        assertThrows(RhinoException.class, () -> this.run("const d = 1;"));
        assertThrows(IllegalStateException.class, this::resume);
    }
}
