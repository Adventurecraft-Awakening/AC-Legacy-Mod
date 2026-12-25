package dev.adventurecraft.awakening.world.level.chunk;

import net.minecraft.world.level.chunk.LevelChunk;

import java.util.function.Function;

/** A ticket whose chunk goes through {@code func} when taken. */
public record MappedChunkTicket(ChunkTicket inner, Function<LevelChunk, LevelChunk> func) implements ChunkTicket {
    public @Override LevelChunk get() {
        return this.func.apply(this.inner.get());
    }

    /** {@code func} never runs for a discarded ticket. */
    public @Override void discard(int x, int z) {
        this.inner.discard(x, z);
    }
}
