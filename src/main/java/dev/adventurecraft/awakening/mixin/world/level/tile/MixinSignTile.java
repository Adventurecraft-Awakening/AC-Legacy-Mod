package dev.adventurecraft.awakening.mixin.world.level.tile;

import dev.adventurecraft.awakening.common.AC_DebugMode;
import dev.adventurecraft.awakening.tile.AC_BlockShapes;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Material;
import net.minecraft.world.level.tile.SignTile;
import net.minecraft.world.level.tile.TileEntityTile;
import net.minecraft.world.level.tile.entity.SignTileEntity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(SignTile.class)
public abstract class MixinSignTile extends TileEntityTile {

    protected MixinSignTile(int i, Material material) {
        super(i, material);
    }

    @Environment(value = EnvType.CLIENT)
    public @Override int getRenderShape() {
        return AC_BlockShapes.BLOCK_SIGN;
    }

    public @Override boolean use(Level level, int x, int y, int z, Player player) {
        // Servers only take the text of a sign that was just placed.
        if (level.isClientSide || !AC_DebugMode.showDebugGuiOnUse(player)) {
            return false;
        }
        if (!(level.getTileEntity(x, y, z) instanceof SignTileEntity sign)) {
            return false;
        }
        player.openSign(sign);
        return true;
    }
}
