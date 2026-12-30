package dev.adventurecraft.awakening.script;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.mozilla.javascript.*;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.PriorityQueue;
import java.util.function.Supplier;

public abstract class Timers {

    private int lastId;
    private final Int2ObjectMap<Timeout> timers = new Int2ObjectOpenHashMap<>();
    private final PriorityQueue<Timeout> timerQueue = new PriorityQueue<>();
    private final ArrayDeque<Timeout> dueTimers = new ArrayDeque<>();

    protected abstract long getTimeMillis();

    /**
     * Runs the callback of a timer. Override it to handle errors, and to resume a callback that sleeps;
     * by default, both are thrown out of {@link #runTimers}.
     */
    protected void runCallback(Supplier<Object> callback) {
        callback.get();
    }

    public void install(Scriptable scope) {
        installMethod(scope, "setTimeout", this::setTimeout);
        installMethod(scope, "clearTimeout", this::clearTimeout);
    }

    private void installMethod(Scriptable scope, String name, SerializableCallable callable) {
        var func = new LambdaFunction(scope, name, 1, callable);
        ScriptableObject.defineProperty(scope, name, func, ScriptableObject.DONTENUM);
    }

    public void runTimers(Context cx, Scriptable scope) {
        long time = this.getTimeMillis();
        // Taken out before any runs, so that one that starts itself again runs once per call.
        while (!this.timerQueue.isEmpty() && this.timerQueue.peek().isDue(time)) {
            this.dueTimers.add(this.timerQueue.poll());
        }
        // If a callback throws, the rest runs in the next call.
        while (!this.dueTimers.isEmpty()) {
            Timeout t = this.dueTimers.poll();
            // One that ran before it may have cleared it.
            if (this.timers.remove(t.id) != null) {
                this.runCallback(() -> {
                    cx.processMicrotasks();
                    // Only functions from a script can sleep. Rhino refuses others here, such as bound ones.
                    return t.func instanceof JSFunction
                        ? cx.callFunctionWithContinuations(t.func, scope, t.funcArgs)
                        : t.func.call(cx, scope, scope, t.funcArgs);
                });
            }
        }
    }

    private Object setTimeout(Context cx, Scriptable scope, Scriptable thisObj, Object[] args) {
        if (args.length == 0) {
            throw ScriptRuntime.typeError("Expected function parameter");
        }
        if (!(args[0] instanceof Function func)) {
            throw ScriptRuntime.typeError("Expected first argument to be a function");
        }

        long expiration = this.getTimeMillis();
        if (args.length > 1) {
            expiration += ScriptRuntime.toInt32(args[1]);
        }

        Object[] funcArgs = ScriptRuntime.emptyArgs;
        if (args.length > 2) {
            funcArgs = Arrays.copyOfRange(args, 2, args.length);
        }

        int id = ++this.lastId;
        var t = new Timeout(id, expiration, func, funcArgs);

        this.timers.put(id, t);
        this.timerQueue.add(t);
        return id;
    }

    private Object clearTimeout(Context cx, Scriptable scope, Scriptable thisObj, Object[] args) {
        if (args.length == 1) {
            int id = ScriptRuntime.toInt32(args[0]);
            Timeout t = this.timers.remove(id);
            if (t != null) {
                this.timerQueue.remove(t);
            }
        }
        return Undefined.instance;
    }

    private record Timeout(int id, long expiration, Function func, Object[] funcArgs) implements Comparable<Timeout> {
        public boolean isDue(long time) {
            return this.expiration - time <= 0;
        }

        public @Override int compareTo(Timeout o) {
            int order = Long.compare(this.expiration, o.expiration);
            return order != 0 ? order : Integer.compare(this.id, o.id);
        }
    }
}
