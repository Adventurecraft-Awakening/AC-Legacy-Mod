package dev.adventurecraft.awakening.extension.world.level.tile;

import net.minecraft.world.level.tile.entity.TileEntity;

import javax.annotation.Nullable;

public interface ExTileEntityTile {

    /** Makes the tile entity that this tile saved as {@code id}, or returns null if the id is another tile's. */
    @Nullable TileEntity ac$newTileEntity(String id);
}
