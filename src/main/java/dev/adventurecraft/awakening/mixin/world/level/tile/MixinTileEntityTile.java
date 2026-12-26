package dev.adventurecraft.awakening.mixin.world.level.tile;

import dev.adventurecraft.awakening.extension.world.level.tile.ExTileEntityTile;
import net.minecraft.world.level.tile.TileEntityTile;
import net.minecraft.world.level.tile.entity.TileEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import javax.annotation.Nullable;

@Mixin(TileEntityTile.class)
public abstract class MixinTileEntityTile implements ExTileEntityTile {

    @Unique private @Nullable Class<? extends TileEntity> tileEntityType;

    @Shadow
    protected abstract TileEntity newTileEntity();

    @Override
    public @Nullable Class<? extends TileEntity> ac$tileEntityType() {
        if (this.tileEntityType == null) {
            TileEntity entity = this.newTileEntity();
            if (entity != null) {
                this.tileEntityType = entity.getClass();
            }
        }
        return this.tileEntityType;
    }
}
