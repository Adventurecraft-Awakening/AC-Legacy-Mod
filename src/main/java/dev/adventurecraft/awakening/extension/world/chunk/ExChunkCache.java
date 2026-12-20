package dev.adventurecraft.awakening.extension.world.chunk;

import dev.adventurecraft.awakening.world.level.chunk.ChunkCacheStats;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.storage.ChunkStorage;

import java.util.function.Consumer;

public interface ExChunkCache {

    void init(Level level, ChunkStorage storage, ChunkSource source);

    int getCapacity();

    void resize();

    void ac$requestChunks(int x0, int z0, int x1, int z1, boolean wait);

    ChunkCacheStats ac$getStats();

    /**
     * Makes the unload sweep leave chunks near (x, z) alone, as it does for chunks near the
     * centre, until {@link #ac$stopKeepingLoadedAround()}. Call it every tick it applies.
     */
    void ac$keepLoadedAround(int x, int z);

    void ac$stopKeepingLoadedAround();

    /** Calls {@code action} with every chunk in the cache's slots, not the empty chunk. */
    void ac$forEachLoaded(Consumer<LevelChunk> action);
}
