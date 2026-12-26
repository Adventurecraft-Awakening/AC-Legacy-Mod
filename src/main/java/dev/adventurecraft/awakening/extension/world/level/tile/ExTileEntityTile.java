package dev.adventurecraft.awakening.extension.world.level.tile;

import net.minecraft.world.level.tile.entity.TileEntity;

import javax.annotation.Nullable;

public interface ExTileEntityTile {

    /** The type of tile entity the tile makes, or null if something else makes it, as for moving pistons. */
    @Nullable Class<? extends TileEntity> ac$tileEntityType();
}
