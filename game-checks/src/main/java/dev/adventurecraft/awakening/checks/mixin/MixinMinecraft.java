package dev.adventurecraft.awakening.checks.mixin;

import dev.adventurecraft.awakening.checks.ChatCheck;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Has a higher priority than the mixin of Adventurecraft, as that overwrites these methods. */
@Mixin(value = Minecraft.class, priority = 1100)
public abstract class MixinMinecraft {

    /** The game looks for the screenshot key after each frame. */
    @Inject(method = "checkScreenshot", at = @At("HEAD"))
    private void afterRender(CallbackInfo ci) {
        ChatCheck.afterRender((Minecraft) (Object) this);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void countTick(CallbackInfo ci) {
        ChatCheck.tick();
    }
}
