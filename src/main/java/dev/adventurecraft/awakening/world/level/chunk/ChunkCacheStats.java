package dev.adventurecraft.awakening.world.level.chunk;

/**
 * What a chunk cache holds, for the debug HUD.
 *
 * @param loaded      chunks in the cache's slots
 * @param far         loaded chunks further than the load distance from the cache's centre, along
 *                    either axis
 * @param capacity    number of slots
 * @param loadedBytes bytes in the block, data, light and height arrays of the loaded chunks
 * @param readyBytes  the same arrays' bytes for the chunks of queued tickets that have finished
 *                    loading or generating them
 */
public record ChunkCacheStats(int loaded, int far, int capacity, long loadedBytes, long readyBytes) {
}
