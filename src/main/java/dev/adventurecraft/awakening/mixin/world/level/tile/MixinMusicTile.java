package dev.adventurecraft.awakening.mixin.world.level.tile;

import net.minecraft.world.level.tile.MusicTile;
import net.minecraft.world.level.tile.entity.TileEntity;
import org.spongepowered.asm.mixin.Mixin;

import javax.annotation.Nullable;

@Mixin(MusicTile.class)
public abstract class MixinMusicTile extends MixinTileEntityTile {

    /** Vanilla saves note blocks as "Music", which is the id of AC's music block here. */
    @Override
    public @Nullable TileEntity ac$newTileEntity(String id) {
        return super.ac$newTileEntity(id.equals("Music") ? "Note" : id);
    }
}
