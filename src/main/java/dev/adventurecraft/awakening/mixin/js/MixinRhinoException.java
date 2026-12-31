package dev.adventurecraft.awakening.mixin.js;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.extension.js.ExContext;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.ScriptStackElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

@Mixin(
    value = RhinoException.class,
    remap = false
)
public abstract class MixinRhinoException {

    /** Null if there are none. */
    @Unique
    private ScriptStackElement @Nullable [][] outerScripts;

    @Shadow
    public abstract ScriptStackElement[] getScriptStack(int limit, String hideFunction);

    @Inject(
        method = "<init>*",
        at = @At("TAIL")
    )
    private void locateOuterScripts(CallbackInfo ci) {
        var cx = (ExContext) Context.getCurrentContext();
        if (cx != null) {
            ScriptStackElement[][] scripts = cx.locateOuterScripts();
            this.outerScripts = scripts.length == 0 ? null : scripts;
        }
    }

    /** Also for the stack of errors in JavaScript. */
    @ModifyReturnValue(
        method = "getScriptStack(ILjava/lang/String;)[Lorg/mozilla/javascript/ScriptStackElement;",
        at = @At("RETURN")
    )
    private ScriptStackElement[] addOuterScripts(
        ScriptStackElement[] stack,
        @Local(argsOnly = true) int limit,
        @Local(argsOnly = true) @Nullable String hideFunction
    ) {
        if (this.outerScripts == null) {
            return stack;
        }
        var all = Stream.concat(Arrays.stream(stack), Arrays.stream(this.outerScripts).flatMap(Arrays::stream));
        if (hideFunction != null) {
            // The stack starts at the caller of this function, which Rhino only looks for in the inner script.
            all = Arrays.stream(this.getScriptStack(-1, null))
                .dropWhile(script -> !hideFunction.equals(script.functionName))
                .skip(1);
        }
        return (limit < 0 ? all : all.limit(limit)).toArray(ScriptStackElement[]::new);
    }

    /** Rhino puts the lines of a script below the interpreter that ran it. Those of the outer scripts go to the others. */
    @ModifyReturnValue(
        method = "generateStackTrace",
        at = @At("RETURN")
    )
    private String addOuterScripts(String trace) {
        if (this.outerScripts == null) {
            return trace;
        }
        var text = new StringBuilder();
        int next = 0;
        List<String> lines = trace.lines().toList();
        for (int i = 0; i < lines.size(); i++) {
            text.append(lines.get(i)).append(System.lineSeparator());
            if (next == this.outerScripts.length || !lines.get(i).contains(".Interpreter.interpretLoop(") ||
                i + 1 < lines.size() && lines.get(i + 1).startsWith("\tat script")) {
                continue;
            }
            for (ScriptStackElement script : this.outerScripts[next++]) {
                text.append("\tat script").append(script.functionName == null ? "" : "." + script.functionName);
                text.append("(%s:%d)".formatted(script.fileName, script.lineNumber)).append(System.lineSeparator());
            }
        }
        return text.toString();
    }
}
