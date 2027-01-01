package dev.adventurecraft.awakening.mixin.client.renderer.entity;

import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class MixinLivingEntityRenderer {

    /** Draws all parts of the model at once. */
    @Redirect(
        method = "render(Lnet/minecraft/world/entity/Mob;DDDFF)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;render(FFFFFF)V"))
    private void renderAtOnce(Model model, float walk, float walkSpeed, float bob, float yaw, float pitch, float scale) {
        Tesselator.instance.begin();
        try {
            model.render(walk, walkSpeed, bob, yaw, pitch, scale);
        }
        finally {
            // The caller only logs exceptions, and the next draw would fail if this one is still open.
            Tesselator.instance.end();
        }
    }

    /** Draws no debug id for a mob outside the level, like the one shown in a spawner. */
    @Inject(method = "renderNameTags", at = @At("HEAD"), cancellable = true)
    private void onlyIdsInLevel(Mob mob, double x, double y, double z, CallbackInfo ci) {
        if (!mob.inChunk) {
            ci.cancel();
        }
    }
}
