package dev.adventurecraft.awakening.script;

import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.ContinuationPending;
import org.mozilla.javascript.Scriptable;

import java.util.function.Consumer;

/** A script that sleeps. */
final class ScriptContinuation implements ScriptResult {

    final ContinuationPending pending;
    final long wakeUp;
    final Scriptable scope;
    /** Gets the value of the script once it is done, if anything waits for that. */
    @Nullable Consumer<Object> onDone;

    ScriptContinuation(ContinuationPending pending, long wakeUp, Scriptable scope) {
        this.pending = pending;
        this.wakeUp = wakeUp;
        this.scope = scope;
    }
}
