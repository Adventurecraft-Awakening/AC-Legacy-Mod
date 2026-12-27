package dev.adventurecraft.awakening.mixin.client.renderer.entity;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class MixinLivingEntityRenderer {

    /** Draws no debug id for a mob outside the level, like the one shown in a spawner. */
    @Inject(method = "renderNameTags", at = @At("HEAD"), cancellable = true)
    private void onlyIdsInLevel(Mob mob, double x, double y, double z, CallbackInfo ci) {
        if (!mob.inChunk) {
            ci.cancel();
        }
    }
}
