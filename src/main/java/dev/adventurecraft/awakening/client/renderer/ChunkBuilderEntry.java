package dev.adventurecraft.awakening.client.renderer;

import net.minecraft.client.renderer.Chunk;

/** A finished mesh build: {@code build} is the number {@code chunk} gave it when the build started. */
public record ChunkBuilderEntry(ChunkBuilder builder, Chunk chunk, int build) {
}
