package dev.adventurecraft.awakening.mixin.js;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.extension.js.ExContext;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Interpreter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = Interpreter.class,
    remap = false
)
public abstract class MixinInterpreter {

    /**
     * Rhino links the first frame of a script to the last one of the script around it, only for the traces of errors.
     * A script that sleeps would keep those frames, and one that starts itself again after each sleep would keep those
     * of all runs before it. {@link MixinRhinoException} has the locations instead.
     */
    @ModifyExpressionValue(
        method = "initFrame",
        at = @At(
            value = "FIELD",
            target = "Lorg/mozilla/javascript/Context;lastInterpreterFrame:Ljava/lang/Object;"
        )
    )
    private static @Nullable Object startWithoutOuterFrame(Object lastFrame, @Local(argsOnly = true) Context cx) {
        return ((ExContext) cx).isStartingScript() ? null : lastFrame;
    }
}
