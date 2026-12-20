package dev.adventurecraft.awakening.mixin.client.multiplayer;

import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.extension.world.level.chunk.ExDataLayer;
import net.minecraft.client.multiplayer.MultiplayerChunkCache;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MultiplayerChunkCache.class)
public abstract class MixinMultiplayerChunkCache {

    /** A new chunk from the server starts with full sky light, through the layer instead of its array. */
    @Redirect(
        method = "loadChunk",
        at = @At(
            value = "INVOKE",
            target = "Ljava/util/Arrays;fill([BB)V"
        )
    )
    private void fillSkyLight(byte[] array, byte value, @Local LevelChunk chunk) {
        ((ExDataLayer) chunk.skyLight).ac$fill(15);
    }
}
