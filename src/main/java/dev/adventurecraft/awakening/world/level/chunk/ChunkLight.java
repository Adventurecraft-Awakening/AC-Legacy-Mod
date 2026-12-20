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

    /** Buffers for {@link #spread}, reused per thread: world generation workers and the main thread. */
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private static final class Scratch {
        final byte[] light = new byte[16 * 16 * HEIGHT];
        final IntFifoQueue queue = new IntFifoQueue(1 << 15);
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
            columnSky(blocks, skyLight);
            spread(blocks, skyLight, maxHeight(heightMap));
        }

        Arrays.fill(blockLight, (byte) 0);
        for (int i = 0; i < blocks.length; i++) {
            int id = blocks[i] & 0xFF;
            int light = emission[id];
            if (light == 0) {
                continue;
            }
            if (light < 0) {
                light = positional.lightAt(i);
            }
            setNibble(blockLight, i, light);
        }
        spread(blocks, blockLight, HEIGHT);
    }

    /** The highest value in a heightmap. At and above it, every column is open sky. */
    public static int maxHeight(byte[] heightMap) {
        int max = 0;
        for (byte h : heightMap) {
            max = Math.max(max, h & 0xFF);
        }
        return max;
    }

    /**
     * Sky light straight down each column, as {@code LevelChunk.recalcHeightmap} computes it: 15
     * at the top, less each block's light opacity on the way down, 0 once it runs out.
     */
    public static void columnSky(byte[] blocks, byte[] skyLight) {
        Arrays.fill(skyLight, (byte) 0);
        for (int column = 0; column < blocks.length; column += HEIGHT) {
            int light = 15;
            int y = HEIGHT - 1;
            while (true) {
                light -= Tile.lightBlock[blocks[column + y] & 0xFF];
                if (light > 0) {
                    setNibble(skyLight, column + y, light);
                }
                if (--y <= 0 || light <= 0) {
                    break;
                }
            }
        }
    }

    /**
     * Spreads light within one chunk from the values already in {@code nibbles}. A block gets the
     * brightest neighbour's light minus its own light opacity (at least 1), the rule of
     * {@code LightUpdate.update}. Values are only raised. Light from neighbouring chunks is not seen
     * here; it has to cross the border through the level's light updates.
     *
     * @param maxY only blocks below this height start spreading; above it the caller knows nothing
     *             can rise (for sky light, the highest column)
     */
    public static void spread(byte[] blocks, byte[] nibbles, int maxY) {
        Scratch scratch = SCRATCH.get();
        byte[] light = scratch.light;
        for (int i = 0; i < light.length; i += 2) {
            int pair = nibbles[i >> 1];
            light[i] = (byte) (pair & 0xF);
            light[i + 1] = (byte) ((pair >> 4) & 0xF);
        }

        IntFifoQueue queue = scratch.queue;
        for (int column = 0; column < blocks.length; column += HEIGHT) {
            for (int y = 0; y < maxY; y++) {
                if (light[column + y] > 1) {
                    queue.enqueue(column + y);
                }
            }
        }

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

        for (int i = 0; i < light.length; i += 2) {
            nibbles[i >> 1] = (byte) (light[i] | (light[i + 1] << 4));
        }
    }

    public static int getNibble(byte[] nibbles, int i) {
        int pair = nibbles[i >> 1];
        return (i & 1) == 0 ? pair & 0xF : (pair >> 4) & 0xF;
    }

    public static void setNibble(byte[] nibbles, int i, int value) {
        int j = i >> 1;
        if ((i & 1) == 0) {
            nibbles[j] = (byte) ((nibbles[j] & 0xF0) | (value & 0xF));
        }
        else {
            nibbles[j] = (byte) ((nibbles[j] & 0x0F) | ((value & 0xF) << 4));
        }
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
