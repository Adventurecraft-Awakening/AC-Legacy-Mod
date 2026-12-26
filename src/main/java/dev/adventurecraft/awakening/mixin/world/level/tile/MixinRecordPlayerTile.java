package dev.adventurecraft.awakening.mixin.world.level.tile;

import dev.adventurecraft.awakening.extension.world.ExWorld;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.tile.RecordPlayerTile;
import net.minecraft.world.level.tile.entity.RecordPlayerTileEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RecordPlayerTile.class)
public abstract class MixinRecordPlayerTile {

    /** When the tile is removed, another one is there already, and a missing entity can't be made anymore. */
    @Inject(
        method = "dropRecording",
        at = @At("HEAD"),
        cancellable = true
    )
    private void skipWithoutEntity(Level level, int x, int y, int z, CallbackInfo ci) {
        if (((ExWorld) level).ac$tryGetTileEntity(x, y, z, RecordPlayerTileEntity.class) == null) {
            ci.cancel();
        }
    }
}
