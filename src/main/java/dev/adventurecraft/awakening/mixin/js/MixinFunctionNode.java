package dev.adventurecraft.awakening.mixin.js;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.mozilla.javascript.ast.AstNode;
import org.mozilla.javascript.ast.FunctionNode;
import org.mozilla.javascript.ast.Name;
import org.mozilla.javascript.ast.NodeVisitor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(
    value = FunctionNode.class,
    remap = false
)
public abstract class MixinFunctionNode {

    @Shadow
    public abstract List<Object> getDefaultParams();

    /** Rhino visits the parameters, but not their default values. */
    @WrapOperation(
        method = "visit",
        at = @At(
            value = "INVOKE",
            target = "Lorg/mozilla/javascript/ast/AstNode;visit(Lorg/mozilla/javascript/ast/NodeVisitor;)V",
            ordinal = 0
        )
    )
    private void visitDefaultValue(AstNode parameter, NodeVisitor visitor, Operation<Void> original) {
        original.call(parameter, visitor);
        List<Object> defaults = this.getDefaultParams(); // Each name, followed by its value.
        int index = defaults != null && parameter instanceof Name name ? defaults.indexOf(name.getIdentifier()) : -1;
        if (index >= 0) {
            ((AstNode) defaults.get(index + 1)).visit(visitor);
        }
    }
}
