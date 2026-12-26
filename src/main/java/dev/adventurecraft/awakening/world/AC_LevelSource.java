package dev.adventurecraft.awakening.world;

import dev.adventurecraft.awakening.common.AC_TriggerManager;
import dev.adventurecraft.awakening.util.NibbleBuffer;
import net.minecraft.world.level.tile.entity.TileEntity;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;

public interface AC_LevelSource {

    /**
     * The block's tile entity as it is, or null if it has none or one of another type. Never changes
     * the level, so code that only looks at or draws a block should use this one.
     *
     * @param type null for any type.
     */
    @Nullable <E extends TileEntity> E ac$tryGetTileEntity(int x, int y, int z, @Nullable Class<E> type);

    /**
     * The block's tile entity. If it has none or one of another type, a level first lets the tile make
     * a new one. Null if the tile makes none, or one of another type.
     *
     * @param type null for any type.
     */
    <E extends TileEntity> E ac$getTileEntity(int x, int y, int z, @Nullable Class<E> type);

    /**
     * The trigger areas, in level coordinates. Tiles that look or shine differently while triggered
     * must ask the view they are given, not the level: chunk meshing runs on workers, and its view has
     * a copy of the areas around it. Only the level's own manager may be changed.
     */
    AC_TriggerManager getTriggerManager();

    void getTileColumn(ByteBuffer buffer, int x, int y0, int z, int y1);

    void getDataColumn(DataType type, NibbleBuffer buffer, int x, int y0, int z, int y1);

    enum DataType {
        BLOCK_META,
        BLOCK_LIGHT,
        SKY_LIGHT;
    }
}
