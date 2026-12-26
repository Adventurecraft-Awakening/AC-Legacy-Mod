package dev.adventurecraft.awakening.world.level.chunk;

import dev.adventurecraft.awakening.collections.IntFifoQueue;
import dev.adventurecraft.awakening.extension.block.ExBlock;
import net.minecraft.world.level.tile.Tile;

import java.util.Arrays;

/**
 * Light of one chunk, computed from its own arrays without touching the level. Arrays are indexed
 * {@code x << 11 | z << 7 | y}; light arrays hold nibbles in that order (even index in the low
 * nibble), as {@code DataLayer} does.
 */
public final class ChunkLight {

    public static final int HEIGHT = 128;
    private static final int X_STEP = 1 << 11;
    private static final int Z_STEP = 1 << 7;

    /** Buffers for {@link #fill}, reused per thread: world generation workers and the main thread. */
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private static final class Scratch {
        final byte[] light = new byte[16 * 16 * HEIGHT];
        final IntFifoQueue queue = new IntFifoQueue(1 << 15);
        final byte[][] flat = new byte[2][16 * 16 * HEIGHT / 2];
    }

    /**
     * Two arrays of nibbles per thread, for callers that compute a chunk's light here and then copy
     * it into the chunk's layers.
     */
    public static byte[][] flatScratch() {
        return SCRATCH.get().flat;
    }

    /** Block light of a block whose light depends on its position, asked of the level. */
    @FunctionalInterface
    public interface PositionalLight {
        int lightAt(int index);
    }

    private ChunkLight() {
    }

    /**
     * Block light emitted by each tile id, or -1 where the light depends on the position and
     * the block has to be asked. Built per chunk: 256 lookups instead of one virtual call for
     * each of the chunk's 32,768 blocks.
     */
    public static byte[] emissionTable() {
        byte[] emission = new byte[256];
        for (int id = 0; id < emission.length; id++) {
            Tile tile = Tile.tiles[id];
            if (tile != null) {
                emission[id] = ((ExBlock) tile).hasPositionalLight() ? -1 : (byte) Tile.lightEmission[id];
            }
        }
        return emission;
    }

    /**
     * Sky and block light of a chunk whose generation is done, from its blocks and an up-to-date
     * heightmap.
     *
     * @param emission block light per tile id, or -1 where {@code positional} has to be asked
     * @param sky      whether the dimension has sky light; without it {@code skyLight} is untouched
     */
    public static void finish(
        byte[] blocks,
        byte[] heightMap,
        byte[] emission,
        PositionalLight positional,
        boolean sky,
        byte[] skyLight,
        byte[] blockLight
    ) {
        if (sky) {
            sky(blocks, heightMap, skyLight);
        }

        block(blocks, emission, positional, blockLight);
    }

    /**
     * Block light of a chunk: what each block emits, then {@link #fill}. Each emitter with light
     * above 1 is queued.
     *
     * @param emission block light per tile id, or -1 where {@code positional} has to be asked
     */
    public static void block(byte[] blocks, byte[] emission, PositionalLight positional, byte[] blockLight) {
        Scratch scratch = SCRATCH.get();
        byte[] light = scratch.light;
        IntFifoQueue queue = scratch.queue;
        Arrays.fill(light, (byte) 0);
        boolean any = false;
        for (int i = 0; i < blocks.length; i++) {
            int value = emission[blocks[i] & 0xFF];
            if (value == 0) {
                continue;
            }
            if (value < 0) {
                value = positional.lightAt(i);
            }
            // A nibble, as stored.
            value &= 0xF;
            light[i] = (byte) value;
            any |= value != 0;
            if (value > 1) {
                queue.enqueue(i);
            }
        }
        if (!any) {
            Arrays.fill(blockLight, (byte) 0);
            return;
        }
        fill(blocks, light, queue);
        pack(light, blockLight);
    }

    /**
     * Sky light of a chunk: straight down each column, as {@code LevelChunk.recalcHeightmap}
     * computes it (15 at the top, less each block's light opacity on the way down, 0 once it runs
     * out, y 0 never lit), then {@link #fill}.
     *
     * @param heightMap up to date with {@code blocks}, as {@code LevelChunk.recalcHeightmapOnly}
     *                  computes it: in each column, the blocks from its height up let all light
     *                  through, and a column with a block at y 127 has height 128
     */
    public static void sky(byte[] blocks, byte[] heightMap, byte[] skyLight) {
        Scratch scratch = SCRATCH.get();
        byte[] light = scratch.light;
        Arrays.fill(light, (byte) 0);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int column = x << 11 | z << 7;
                int h = height(heightMap, x, z);
                // Open sky down to the column's height (none at 128), then the walk on down.
                Arrays.fill(light, column + Math.max(h, 1), column + HEIGHT, (byte) 15);
                int value = 15;
                for (int y = h - 1; y > 0; y--) {
                    value -= Tile.lightBlock[blocks[column + y] & 0xFF];
                    if (value <= 0) {
                        break;
                    }
                    light[column + y] = (byte) value;
                }
            }
        }

        IntFifoQueue queue = scratch.queue;
        seedSky(light, heightMap, queue);
        fill(blocks, light, queue);
        pack(light, skyLight);
    }

    /**
     * Queues the blocks with light above 1 whose light can still reach a neighbour. Same result
     * as queueing them all: the fill only raises light, so it ends at the same values whatever
     * order it goes in, as long as every block that can raise a neighbour is queued.
     * <p>
     * In a column of height {@code h} below 128, the blocks from {@code max(h, 1)} up are open
     * sky with light 15, and can only raise a neighbour that is darker than 14:
     * <ul>
     * <li>above: 15 as well, or none at y 127;</li>
     * <li>below: 15 as well, or the block at {@code h - 1}, which the column walk already set to
     * 15 less its light opacity (at least 1 there, since that block ends the open sky), as the fill
     * would. Except at y 0, which the walk never lights: y 1 is queued when {@code h <= 1};</li>
     * <li>beside: 15, unless that column is higher. So only the blocks below the highest of the
     * four columns beside are queued.</li>
     * </ul>
     * Below {@code h} every block with light above 1 is queued.
     */
    private static void seedSky(byte[] light, byte[] heightMap, IntFifoQueue queue) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int column = x << 11 | z << 7;
                int h = height(heightMap, x, z);
                for (int y = 0; y < h; y++) {
                    if (light[column + y] > 1) {
                        queue.enqueue(column + y);
                    }
                }

                int beside = 0;
                if (x > 0) {
                    beside = Math.max(beside, height(heightMap, x - 1, z));
                }
                if (x < 15) {
                    beside = Math.max(beside, height(heightMap, x + 1, z));
                }
                if (z > 0) {
                    beside = Math.max(beside, height(heightMap, x, z - 1));
                }
                if (z < 15) {
                    beside = Math.max(beside, height(heightMap, x, z + 1));
                }
                int end = h <= 1 ? Math.max(beside, 2) : beside;
                for (int y = Math.max(h, 1); y < end; y++) {
                    queue.enqueue(column + y);
                }
            }
        }
    }

    private static int height(byte[] heightMap, int x, int z) {
        return heightMap[z << 4 | x] & 0xFF;
    }

    /**
     * Spreads light within one chunk from the queued blocks: a block gets the brightest
     * neighbour's light minus its own light opacity (at least 1), the rule of
     * {@code LightUpdate.update}. Values are only raised; each raised block is queued in turn,
     * until the queue is empty. Light from neighbouring chunks is not seen here; it has to cross
     * the border through the level's light updates.
     */
    private static void fill(byte[] blocks, byte[] light, IntFifoQueue queue) {
        while (!queue.isEmpty()) {
            int i = queue.dequeue();
            int value = light[i];
            if (value <= 1) {
                continue;
            }
            int y = i & (HEIGHT - 1);
            int z = (i >> 7) & 15;
            int x = i >> 11;
            if (y > 0) {
                raise(blocks, light, queue, i - 1, value);
            }
            if (y < HEIGHT - 1) {
                raise(blocks, light, queue, i + 1, value);
            }
            if (z > 0) {
                raise(blocks, light, queue, i - Z_STEP, value);
            }
            if (z < 15) {
                raise(blocks, light, queue, i + Z_STEP, value);
            }
            if (x > 0) {
                raise(blocks, light, queue, i - X_STEP, value);
            }
            if (x < 15) {
                raise(blocks, light, queue, i + X_STEP, value);
            }
        }
    }

    /** Packs a byte per block into nibbles. */
    private static void pack(byte[] light, byte[] nibbles) {
        for (int i = 0; i < light.length; i += 2) {
            nibbles[i >> 1] = (byte) (light[i] | (light[i + 1] << 4));
        }
    }

    public static int getNibble(byte[] nibbles, int i) {
        int pair = nibbles[i >> 1];
        return (i & 1) == 0 ? pair & 0xF : (pair >> 4) & 0xF;
    }

    /** How much light a block takes away on the way through it: its light opacity, at least 1. */
    public static int opacity(byte block) {
        return Math.max(Tile.lightBlock[block & 0xFF], 1);
    }

    private static void raise(byte[] blocks, byte[] light, IntFifoQueue queue, int i, int from) {
        int value = from - opacity(blocks[i]);
        if (value > light[i]) {
            light[i] = (byte) value;
            queue.enqueue(i);
        }
    }
}
