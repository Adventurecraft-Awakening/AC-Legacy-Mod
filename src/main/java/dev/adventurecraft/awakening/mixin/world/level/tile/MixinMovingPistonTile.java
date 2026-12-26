package dev.adventurecraft.awakening.mixin.world.level.tile;

import net.minecraft.world.level.tile.entity.TileEntity;
import net.minecraft.world.level.tile.piston.MovingPistonTile;
import net.minecraft.world.level.tile.piston.PistonMovingTileEntity;
import org.spongepowered.asm.mixin.Mixin;

import javax.annotation.Nullable;

@Mixin(MovingPistonTile.class)
public abstract class MixinMovingPistonTile extends MixinTileEntityTile {

    /** The tile makes no entity itself; pistons set one when they start to move. */
    @Override
    public @Nullable TileEntity ac$newTileEntity(String id) {
        return id.equals("Piston") ? new PistonMovingTileEntity() : null;
    }
}
