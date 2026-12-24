package dev.adventurecraft.awakening.mixin.client.player.input;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.extension.entity.ExEntity;
import net.minecraft.client.player.input.KeyboardInput;
import net.minecraft.world.entity.player.Player;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(KeyboardInput.class)
public abstract class MixinKeyboardInput {

    /** Sneaking descends while flying, so it must not slow the horizontal input as it does on foot. */
    @ModifyExpressionValue(
        method = "tick",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/player/input/KeyboardInput;isSneaking:Z",
            opcode = Opcodes.GETFIELD
        )
    )
    private boolean keepSpeedWhileFlying(boolean isSneaking, @Local(argsOnly = true) Player player) {
        return isSneaking && !((ExEntity) player).getIsFlying();
    }
}
