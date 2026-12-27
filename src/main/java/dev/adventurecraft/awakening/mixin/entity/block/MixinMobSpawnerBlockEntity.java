package dev.adventurecraft.awakening.mixin.entity.block;

import dev.adventurecraft.awakening.extension.entity.ExEntityRegistry;
import net.minecraft.world.level.tile.entity.MobSpawnerTileEntity;
import net.minecraft.world.level.tile.entity.TileEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MobSpawnerTileEntity.class)
public abstract class MixinMobSpawnerBlockEntity extends TileEntity {

    @Shadow
    private String entityId;

    @Shadow
    public double spin;

    @Shadow
    public double oSpin;

    /** The monsters would vanish at once, so don't spin, burn or spawn. */
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void standStillOnPeaceful(CallbackInfo ci) {
        if (this.level.difficulty == 0 && ExEntityRegistry.isRemovedOnPeaceful(this.entityId)) {
            // Otherwise the mob is drawn turning between the last two angles.
            this.oSpin = this.spin;
            ci.cancel();
        }
    }
}
