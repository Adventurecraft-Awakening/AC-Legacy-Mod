package dev.adventurecraft.awakening.mixin.item;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.item.MapItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MapItem.class)
public abstract class MixinMapItem {

    /**
     * The map reads the chunk's block at the heightmap's height straight from its array, which has
     * no y 128: a column with a block at y 127 has height 128, and the read lands in the next
     * column, or past the array's end in the chunk's last column. Above y 127 is open sky, so start
     * at y 127.
     */
    @ModifyExpressionValue(
        method = "update",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;getHeightmap(II)I"
        )
    )
    private int clampHeightToChunk(int height) {
        return Math.min(height, 127);
    }
}
