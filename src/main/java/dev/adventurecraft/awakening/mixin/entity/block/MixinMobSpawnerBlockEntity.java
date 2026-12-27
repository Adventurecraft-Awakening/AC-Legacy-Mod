package dev.adventurecraft.awakening.mixin.entity.block;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.adventurecraft.awakening.extension.entity.ExEntityRegistry;
import net.minecraft.world.level.tile.entity.MobSpawnerTileEntity;
import net.minecraft.world.level.tile.entity.TileEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MobSpawnerTileEntity.class)
public abstract class MixinMobSpawnerBlockEntity extends TileEntity {

    @Shadow
    private String entityId;

    /** On Peaceful, spawners of monsters stand still as if no player was near: no spin, flames or mobs. */
    @ModifyExpressionValue(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/tile/entity/MobSpawnerTileEntity;isNearPlayer()Z"
        )
    )
    private boolean standStillOnPeaceful(boolean isNearPlayer) {
        return isNearPlayer && !(this.level.difficulty == 0 && ExEntityRegistry.isRemovedOnPeaceful(this.entityId));
    }
}
