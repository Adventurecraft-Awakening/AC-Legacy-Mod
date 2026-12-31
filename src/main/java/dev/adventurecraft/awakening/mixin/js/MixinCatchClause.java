package dev.adventurecraft.awakening.mixin.js;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import org.mozilla.javascript.ast.AstNode;
import org.mozilla.javascript.ast.CatchClause;
import org.mozilla.javascript.ast.NodeVisitor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = CatchClause.class,
    remap = false
)
public abstract class MixinCatchClause {

    /** Rhino parses "catch {}", which has no variable, but fails to visit it. */
    @WrapWithCondition(
        method = "visit",
        at = @At(
            value = "INVOKE",
            target = "Lorg/mozilla/javascript/ast/AstNode;visit(Lorg/mozilla/javascript/ast/NodeVisitor;)V",
            ordinal = 0
        )
    )
    private boolean hasVariable(AstNode variable, NodeVisitor visitor) {
        return variable != null;
    }
}
