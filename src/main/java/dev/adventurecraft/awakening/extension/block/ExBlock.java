package dev.adventurecraft.awakening.extension.block;

import dev.adventurecraft.awakening.common.AC_DebugMode;
import dev.adventurecraft.awakening.tile.AC_ITriggerBlock;
import dev.adventurecraft.awakening.world.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.tile.Tile;

public interface ExBlock extends AC_TexturedBlock, AC_ITriggerBlock {

    int[] subTypes = new int[256];

    boolean[] neighborLit = new boolean[256];

    // Care has to be taken when overloading onRemove;
    //  * tile entity is removed from chunk.
    //  * inventory is dropped for vanilla blocks.
    //  * trigger regions are removed for AC blocks.
    /**
     * Called on the old tile once its block was replaced. As in vanilla, the level already has the new
     * id at the position, but still the old metadata; the new metadata is written afterwards.
     */
    void ac$onRemove(Level level, int x, int y, int z, boolean dropItems);

    Tile ac$clone();

    Tile setSubTypes(int var1);

    int getTextureNum();

    Tile setTextureNum(int var1);

    static void resetArea(Level world, BlockPos min, BlockPos max) {
        boolean previousState = AC_DebugMode.triggerResetActive;
        AC_DebugMode.triggerResetActive = true;

        // TODO: iterate over chunk slices to avoid getTile overhead
        for (int bX = min.x(); bX <= max.x(); ++bX) {
            for (int bZ = min.z(); bZ <= max.z(); ++bZ) {
                for (int bY = min.y(); bY <= max.y(); ++bY) {
                    int id = world.getTile(bX, bY, bZ);
                    if (id == 0) {
                        continue;
                    }

                    ((ExBlock) Tile.tiles[id]).reset(world, bX, bY, bZ, false);
                }
            }
        }

        AC_DebugMode.triggerResetActive = previousState;
    }
}
