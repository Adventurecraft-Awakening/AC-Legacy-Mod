package dev.adventurecraft.awakening.script;

import dev.adventurecraft.awakening.dom.Node;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.Scriptable;

import java.util.function.Consumer;

/** @param output gets the result or error of the script once it is done, if anything waits for that */
public record ScriptContinuation(long wakeUp, Scriptable scope, @Nullable Consumer<Node> output) {
}
