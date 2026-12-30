package dev.adventurecraft.awakening.mixin.js;

import dev.adventurecraft.awakening.extension.js.ExAstNode;
import org.mozilla.javascript.ast.FunctionCall;
import org.mozilla.javascript.ast.InfixExpression;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(
    value = {InfixExpression.class, FunctionCall.class},
    remap = false
)
public abstract class MixinChainNode implements ExAstNode {

    /** One more than the position, so that 0 is none. */
    @Unique
    private int keptPosition;

    public @Override int getKeptPosition() {
        return this.keptPosition - 1;
    }

    public @Override void keepPosition(int position) {
        this.keptPosition = position + 1;
    }
}
