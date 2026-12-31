package dev.adventurecraft.awakening.script;

import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.RhinoException;

/** How far a script got: it is done, it failed, or it sleeps. */
sealed interface ScriptResult permits ScriptResult.Done, ScriptResult.Failed, ScriptContinuation {

    record Done(@Nullable Object value) implements ScriptResult {
    }

    record Failed(RhinoException error) implements ScriptResult {
    }
}
