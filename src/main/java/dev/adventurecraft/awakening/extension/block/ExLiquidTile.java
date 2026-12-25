package dev.adventurecraft.awakening.extension.block;

import dev.adventurecraft.awakening.common.Coord;
import net.minecraft.world.level.LevelSource;

public interface ExLiquidTile {

    Coord ac$getFlowOffset(LevelSource level, int x, int y, int z);
}
