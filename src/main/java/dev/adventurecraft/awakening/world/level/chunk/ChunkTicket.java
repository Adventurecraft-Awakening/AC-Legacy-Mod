package dev.adventurecraft.awakening.world.level.chunk;


import net.minecraft.world.level.chunk.LevelChunk;

import java.util.function.Function;
import java.util.function.Supplier;

public interface ChunkTicket extends Supplier<LevelChunk> {
    default ChunkTicket thenApply(Function<LevelChunk, LevelChunk> func) {
        return new MappedChunkTicket(this, func);
    }

    /**
     * Drops a ticket nobody will take. No {@link #get()} will throw a failed load anymore, so a
     * failure is logged instead, now or when the load finishes.
     */
    void discard(int x, int z);
}
