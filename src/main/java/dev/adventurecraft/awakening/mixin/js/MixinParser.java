package dev.adventurecraft.awakening.mixin.js;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import org.mozilla.javascript.CompilerEnvirons;
import org.mozilla.javascript.Parser;
import org.mozilla.javascript.ast.AstNode;
import org.mozilla.javascript.ast.ErrorNode;
import org.mozilla.javascript.ast.Name;
import org.mozilla.javascript.ast.PropertyGet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(
    value = Parser.class,
    remap = false
)
public abstract class MixinParser {

    @Shadow
    CompilerEnvirons compilerEnv;

    @Shadow
    private int currentToken;

    @Shadow
    private int currentFlaggedToken;

    @Shadow
    protected abstract void recordComment(int lineno, int column, String comment);

    /**
     * Rhino parses recorded comments like other tokens, so that one inside an expression is an error. For suggestions,
     * this records them, but parses the script as if they weren't there.
     */
    @ModifyExpressionValue(
        method = "peekToken",
        at = @At(
            value = "INVOKE",
            target = "Lorg/mozilla/javascript/CompilerEnvirons;isRecordingComments()Z"
        )
    )
    private boolean skipRecordedComment(boolean isRecording) {
        if (!isRecording || !this.compilerEnv.isIdeMode()) {
            return isRecording;
        }
        this.recordComment(0, 0, ""); // The scanner knows the range. Nothing needs the rest.
        return false;
    }

    /**
     * Without a name after a dot, Rhino drops what is before the dot, and the token after it. For suggestions, this
     * keeps both: the result is a property with an empty name. Scripts that run are parsed as always.
     */
    @ModifyReturnValue(
        method = "propertyAccess",
        at = @At("RETURN"),
        slice = @Slice(
            from = @At(
                value = "INVOKE",
                target = "Lorg/mozilla/javascript/Parser;nextToken()I"
            )
        )
    )
    private AstNode keepTargetWithoutName(
        AstNode result,
        int tt,
        AstNode pn,
        boolean isOptionalChain,
        @Local(name = "dotPos") int dotPos
    ) {
        if (!(result instanceof ErrorNode) || !this.compilerEnv.isIdeMode()) {
            return result;
        }
        // Lets the parser read the token after the dot again. 
        // This loses whether a line break came before it, which is only needed for "++".
        this.currentFlaggedToken = this.currentToken;
        return new PropertyGet(pn, new Name(result.getPosition(), ""), dotPos);
    }
}
