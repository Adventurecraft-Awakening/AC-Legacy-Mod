package dev.adventurecraft.awakening.extension.world.chunk;

import net.minecraft.world.level.chunk.LevelChunk;

import java.util.function.Consumer;

/** A level's chunk source that can list its loaded chunks, in singleplayer and multiplayer. */
public interface ExLoadedChunks {

    /** Calls {@code action} with every loaded chunk, not the empty chunk. */
    void ac$forEachLoaded(Consumer<LevelChunk> action);
}
