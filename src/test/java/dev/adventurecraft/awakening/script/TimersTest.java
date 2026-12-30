package dev.adventurecraft.awakening.script;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContinuationPending;
import org.mozilla.javascript.LambdaFunction;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;

import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimersTest {

    private Context cx;
    private Scriptable scope;
    private long time = 1000;
    private int errors;
    private ContinuationPending sleeping;

    private final Timers timers = new Timers() {
        protected @Override long getTimeMillis() {
            return TimersTest.this.time;
        }

        protected @Override void runCallback(Supplier<Object> callback) {
            try {
                callback.get();
            }
            catch (ContinuationPending pending) {
                TimersTest.this.sleeping = pending;
            }
            catch (RhinoException ex) {
                TimersTest.this.errors++;
            }
        }
    };

    @BeforeEach
    void setUp() {
        this.cx = new Script.CustomContextFactory().enterContext();
        this.scope = this.cx.initSafeStandardObjects(null, false);
        this.timers.install(this.scope);
        this.run("var log = ''; function add(name) { log += name; }");
    }

    @AfterEach
    void tearDown() {
        this.cx.close();
    }

    private Object run(String code) {
        return this.cx.evaluateString(this.scope, code, "test", 1, null);
    }

    private String logAfter(int millis) {
        this.time += millis;
        this.timers.runTimers(this.cx, this.scope);
        return Context.toString(this.run("log"));
    }

    @Test
    void runsAllThatAreDueAtTheSameTime() {
        this.run("setTimeout(add, 50, 'a'); setTimeout(add, 50, 'b'); setTimeout(add, 50, 'c')");
        assertEquals("", this.logAfter(0));
        assertEquals("abc", this.logAfter(50));
        assertEquals("abc", this.logAfter(50));
    }

    @Test
    void shortOneDoesNotWaitForLongOne() {
        this.run("setTimeout(add, 500, 'long'); setTimeout(add, 50, 'short,')");
        assertEquals("short,", this.logAfter(50));
        assertEquals("short,long", this.logAfter(450));
    }

    @Test
    void omittedDelayIsLikeZero() {
        this.run("setTimeout(add, 50, 'a')");
        assertEquals("", this.logAfter(0));
        this.time += 50;
        this.run("setTimeout(add, 0, 'b'); setTimeout(function() { add('c'); }); setTimeout(add, 0, 'd')");
        assertEquals("abcd", this.logAfter(0));
    }

    @Test
    void callbackCanSleep() {
        var sleep = new LambdaFunction(this.scope, "sleep", 0, (cx, scope, thisObj, args) -> {
            throw cx.captureContinuation();
        });
        ScriptableObject.putProperty(this.scope, "sleep", sleep);
        this.run("setTimeout(function(x) { add(x); sleep(); add('c'); }, 50, 'a'); setTimeout(add, 50, 'b')");
        assertEquals("ab", this.logAfter(50));
        this.cx.resumeContinuation(this.sleeping.getContinuation(), this.scope, null);
        assertEquals("abc", this.logAfter(0));
        assertEquals(0, this.errors);
    }

    @Test
    void runsFunctionsThatAreNotFromAScript() {
        ScriptableObject.putProperty(this.scope, "java", new LambdaFunction(this.scope, "java", 1,
            (cx, scope, thisObj, args) -> this.run("add('" + args[0] + "')")));
        this.run("setTimeout(add.bind(null, 'a'), 50); setTimeout(java, 50, 'b')");
        assertEquals("ab", this.logAfter(50));
    }

    @Test
    void errorDoesNotStopTheOthers() {
        this.run("setTimeout(add, 50, 'a'); setTimeout(function() { missing.x; }, 50); setTimeout(add, 50, 'b')");
        assertEquals("ab", this.logAfter(50));
        assertEquals(1, this.errors);
    }

    @Test
    void oneThatStartsItselfAgainRunsOncePerCall() {
        this.run("function again() { add('a'); setTimeout(again, 0); } setTimeout(again, 0)");
        assertEquals("a", this.logAfter(0));
        assertEquals("aa", this.logAfter(0));
    }

    @Test
    void clearedOneDoesNotRun() {
        this.run("""
            var first = setTimeout(add, 50, 'first'), third;
            setTimeout(function() { add('second'); clearTimeout(third); }, 50);
            third = setTimeout(add, 50, 'third');
            clearTimeout(first);
            """);
        assertEquals("second", this.logAfter(50));
    }
}
