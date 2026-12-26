package dev.adventurecraft.awakening.mixin.client.multiplayer;

import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.extension.world.chunk.ExLoadedChunks;
import dev.adventurecraft.awakening.extension.world.level.chunk.ExDataLayer;
import net.minecraft.client.multiplayer.MultiplayerChunkCache;
import net.minecraft.world.level.chunk.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Map;
import java.util.function.Consumer;

@Mixin(MultiplayerChunkCache.class)
public abstract class MixinMultiplayerChunkCache implements ExLoadedChunks {

    @Shadow
    private Map<ChunkPos, LevelChunk> loadedChunks;

    /**
     * {@code hasChunk} can't tell which chunks are loaded: it is always true here, and
     * {@code getChunk} returns the empty chunk for the others.
     */
    @Override
    public void ac$forEachLoaded(Consumer<LevelChunk> action) {
        this.loadedChunks.values().forEach(action);
    }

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
