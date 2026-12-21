package dev.adventurecraft.awakening.client.renderer;

import net.minecraft.client.renderer.Chunk;

/** A mesh build that threw on a worker: {@code build} is the number {@code chunk} gave it when the build started. */
public record FailedChunkBuild(Chunk chunk, int build) {
}
