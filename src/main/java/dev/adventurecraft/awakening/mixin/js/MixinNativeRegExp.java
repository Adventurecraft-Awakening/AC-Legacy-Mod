package dev.adventurecraft.awakening.mixin.js;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.mozilla.javascript.EcmaError;
import org.mozilla.javascript.regexp.NativeRegExp;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Mixin(
    value = NativeRegExp.class,
    remap = false
)
public abstract class MixinNativeRegExp {

    /** Keeps which piece of the pattern an error is about, as its source and column. Rhino leaves these empty. */
    @WrapOperation(
        method = "parseAlternative",
        at = @At(
            value = "INVOKE",
            target = "Lorg/mozilla/javascript/regexp/NativeRegExp;parseTerm(Lorg/mozilla/javascript/regexp/CompilerState;Lorg/mozilla/javascript/regexp/NativeRegExp$ParserParameters;)Z"
        )
    )
    private static boolean keepPieceWithMistake(
        @Coerce Object state,
        @Coerce Object parameters,
        Operation<Boolean> original
    ) {
        var parser = (AccessRegExpState) state;
        int start = parser.getPosition();
        try {
            return original.call(state, parameters);
        }
        catch (EcmaError error) {
            if (error.lineSource() == null) { // Otherwise it is from a piece inside this one.
                error.initLineSource(new String(parser.getPattern(), start, parser.getPosition() - start));
                error.initColumnNumber(start + 1);
            }
            throw error;
        }
    }
}
