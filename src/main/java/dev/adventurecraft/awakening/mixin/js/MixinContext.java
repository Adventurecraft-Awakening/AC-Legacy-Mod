package dev.adventurecraft.awakening.mixin.js;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.adventurecraft.awakening.extension.js.ExContext;
import org.apache.commons.lang3.ArrayUtils;
import org.mozilla.javascript.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.function.Supplier;

/**
 * This mixin is likely to break expectations inside the JS engine, and may break in the future.
 *
 * @implNote TODO: validation/testing
 */
@Mixin(
    value = Context.class,
    remap = false
)
public abstract class MixinContext implements ExContext {

    @Shadow
    NativeCall currentActivationCall;

    @Shadow
    boolean isTopLevelStrict;

    @Shadow
    boolean isContinuationsTopCall;

    @Shadow
    Object lastInterpreterFrame;

    /** The last frame of each script around the one that is running, from the outside in. */
    @Unique
    private Object[] outerFrames = ArrayUtils.EMPTY_OBJECT_ARRAY;

    @WrapMethod(method = "callFunctionWithContinuations(Lorg/mozilla/javascript/Script;Lorg/mozilla/javascript/Scriptable;)Ljava/lang/Object;")
    private Object isolate(Script script, Scriptable scope, Operation<Object> original) {
        return this.ac$isolate(() -> original.call(script, scope));
    }

    @WrapMethod(method = "callFunctionWithContinuations(Lorg/mozilla/javascript/Callable;Lorg/mozilla/javascript/Scriptable;[Ljava/lang/Object;)Ljava/lang/Object;")
    private Object isolate(Callable callable, Scriptable scope, Object[] args, Operation<Object> original) {
        return this.ac$isolate(() -> original.call(callable, scope, args));
    }

    /** Runs a script without the strict mode of the one around it. */
    @Unique
    private Object ac$isolate(Supplier<Object> code) {
        NativeCall outerCall = this.currentActivationCall;
        boolean isOuterStrict = this.isTopLevelStrict;
        Object[] prevOuterFrames = this.outerFrames;
        Object[] nextOuterFrames = this.lastInterpreterFrame == null
            ? prevOuterFrames
            : ArrayUtils.add(prevOuterFrames, this.lastInterpreterFrame);
        this.currentActivationCall = null;
        this.isTopLevelStrict = false;
        this.outerFrames = nextOuterFrames;
        try {
            return code.get();
        }
        finally {
            this.currentActivationCall = outerCall;
            this.isTopLevelStrict = isOuterStrict;
            this.outerFrames = prevOuterFrames;
            // Rhino leaves it set if the script fails to start, such as with a const that exists already. The next
            // callback would then count as a script of its own, and sleep without the code that called it.
            this.isContinuationsTopCall = false;
        }
    }

    public @Override boolean isStartingScript() {
        return this.isContinuationsTopCall;
    }

    public @Override ScriptStackElement[][] locateOuterScripts() {
        Object[] frames = this.outerFrames;
        if (frames.length == 0) {
            return new ScriptStackElement[0][];
        }
        Object lastFrame = this.lastInterpreterFrame;
        this.outerFrames = ArrayUtils.EMPTY_OBJECT_ARRAY; // The exception below would get here again.
        try {
            // Rhino only tells the location of a frame through an exception that comes from there.
            var probe = new EvaluatorException("");
            var interpreter = new Interpreter();
            var scripts = new ArrayList<ScriptStackElement[]>();
            for (int i = frames.length - 1; i >= 0; i--) {
                if (frames[i] == lastFrame) {
                    continue; // The inner script has no frame yet, so the exception itself comes from this one.
                }
                this.lastInterpreterFrame = frames[i];
                interpreter.captureStackInfo(probe);
                Collections.addAll(scripts, interpreter.getScriptStackElements(probe));
            }
            return scripts.toArray(ScriptStackElement[][]::new);
        }
        finally {
            this.lastInterpreterFrame = lastFrame;
            this.outerFrames = frames;
        }
    }

    @Redirect(
        method = "callFunctionWithContinuations*",
        at = @At(
            value = "INVOKE",
            target = "Lorg/mozilla/javascript/ScriptRuntime;hasTopCall(Lorg/mozilla/javascript/Context;)Z"
        )
    )
    private boolean noThrow(Context cx) {
        return false;
    }

    @Inject(
        method = "callFunctionWithContinuations(Lorg/mozilla/javascript/Script;Lorg/mozilla/javascript/Scriptable;)Ljava/lang/Object;",
        cancellable = true,
        at = @At(
            value = "INVOKE",
            target = "Lorg/mozilla/javascript/ScriptRuntime;doTopCall(Lorg/mozilla/javascript/Script;Lorg/mozilla/javascript/Context;Lorg/mozilla/javascript/Scriptable;Lorg/mozilla/javascript/Scriptable;Z)Ljava/lang/Object;"
        )
    )
    private void doTopCall(Script script, Scriptable scope, CallbackInfoReturnable<Object> cir) {
        var cx = (Context) (Object) this;
        if (ScriptRuntime.hasTopCall(cx)) {
            cir.setReturnValue(script.exec(cx, scope, scope));
        }
    }

    @Inject(
        method = "callFunctionWithContinuations(Lorg/mozilla/javascript/Callable;Lorg/mozilla/javascript/Scriptable;[Ljava/lang/Object;)Ljava/lang/Object;",
        cancellable = true,
        at = @At(
            value = "INVOKE",
            target = "Lorg/mozilla/javascript/ScriptRuntime;doTopCall(Lorg/mozilla/javascript/Callable;Lorg/mozilla/javascript/Context;Lorg/mozilla/javascript/Scriptable;Lorg/mozilla/javascript/Scriptable;[Ljava/lang/Object;Z)Ljava/lang/Object;"
        )
    )
    private void doTopCall(Callable callable, Scriptable scope, Object[] args, CallbackInfoReturnable<Object> cir) {
        var cx = (Context) (Object) this;
        if (ScriptRuntime.hasTopCall(cx)) {
            cir.setReturnValue(callable.call(cx, scope, scope, args));
        }
    }
}
