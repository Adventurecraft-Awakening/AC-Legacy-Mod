package dev.adventurecraft.awakening.world.level.chunk;

import dev.adventurecraft.awakening.ACMod;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.concurrent.CompletionStage;

public record CompletionChunkTicket(CompletionStage<LevelChunk> stage) implements ChunkTicket {
    public @Override LevelChunk get() {
        return this.stage.toCompletableFuture().join();
    }

    public @Override void discard(int x, int z) {
        this.stage.whenComplete((_, e) -> {
            if (e != null) {
                ACMod.LOGGER.error("Failed to load discarded chunk at {} {}", x, z, e);
            }
        });
    }
}
