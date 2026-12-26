package dev.adventurecraft.awakening.world;

import dev.adventurecraft.awakening.common.AC_TriggerManager;
import dev.adventurecraft.awakening.util.NibbleBuffer;
import net.minecraft.world.level.tile.entity.TileEntity;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;

public interface AC_LevelSource {

    <E extends TileEntity> E ac$tryGetTileEntity(int x, int y, int z, @Nullable Class<E> type);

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
