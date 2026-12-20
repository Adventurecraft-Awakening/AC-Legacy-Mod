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
        /** Per column ({@code x << 4 | z}): where open sky starts, 128 if it doesn't reach down. */
        final int[] skyTop = new int[16 * 16];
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
     * Block light of a chunk: what each block emits, then {@link #spread}. Emitters are written
     * straight into the spread scratch and queued, the same seeds as {@link #seedAll} would find.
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

    /** The highest value in a heightmap. At and above it, every column is open sky. */
    public static int maxHeight(byte[] heightMap) {
        int max = 0;
        for (byte h : heightMap) {
            max = Math.max(max, h & 0xFF);
        }
        return max;
    }

    /**
     * Sky light of a chunk: straight down each column, as {@code LevelChunk.recalcHeightmap}
     * computes it (15 at the top, less each block's light opacity on the way down, 0 once it runs
     * out, y 0 never lit), then {@link #spread} below the highest column.
     *
     * @param heightMap as {@code LevelChunk.recalcHeightmapOnly} just computed it from
     *                  {@code blocks}: in each column, the blocks from its height to y 126 let all
     *                  light through
     */
    public static void sky(byte[] blocks, byte[] heightMap, byte[] skyLight) {
        Scratch scratch = SCRATCH.get();
        byte[] light = scratch.light;
        int[] skyTop = scratch.skyTop;
        Arrays.fill(light, (byte) 0);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int column = x << 11 | z << 7;
                int h = heightMap[z << 4 | x] & 0xFF;
                int value = 15;
                int y;
                if (Tile.lightBlock[blocks[column + HEIGHT - 1] & 0xFF] == 0) {
                    // Open sky down to the heightmap.
                    Arrays.fill(light, column + Math.max(h, 1), column + HEIGHT, (byte) 15);
                    skyTop[x << 4 | z] = h;
                    y = h - 1;
                }
                else {
                    // A block at the top takes light away; walk the whole column (rare).
                    skyTop[x << 4 | z] = HEIGHT;
                    y = HEIGHT - 1;
                }
                for (; y > 0; y--) {
                    value -= Tile.lightBlock[blocks[column + y] & 0xFF];
                    if (value <= 0) {
                        break;
                    }
                    light[column + y] = (byte) value;
                }
            }
        }

        IntFifoQueue queue = scratch.queue;
        seedSky(light, skyTop, queue, maxHeight(heightMap));
        fill(blocks, light, queue);
        pack(light, skyLight);
    }

    /**
     * Queues the blocks below {@code maxY} that {@link #seedAll} would and whose light can still
     * reach a neighbour. Same result: the fill only raises light, so it ends at the same values
     * whatever order it goes in, as long as every block that can raise a neighbour is queued.
     * <p>
     * In a column open to the sky down to its height {@code h}, the blocks from {@code max(h, 1)}
     * up have light 15 and can only raise a neighbour that is darker than 14:
     * <ul>
     * <li>above: 15 as well, or none at y 127;</li>
     * <li>below: 15 as well, or the block at {@code h - 1}, which the column walk already set to
     * 15 less its light opacity (at least 1 there, since that block ends the open sky), as the fill
     * would. Except at y 0, which the walk never lights: y 1 is queued when {@code h <= 1};</li>
     * <li>beside: 15, unless that column's open sky starts higher up, or doesn't reach down at
     * all. So only the blocks below the highest {@link Scratch#skyTop} of the four columns beside
     * are queued.</li>
     * </ul>
     * Below {@code h}, and in a column whose top block takes light away, every block with light
     * above 1 is queued, as {@link #seedAll} does.
     */
    private static void seedSky(byte[] light, int[] skyTop, IntFifoQueue queue, int maxY) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int c = x << 4 | z;
                int column = c << 7;
                int top = Math.min(skyTop[c], maxY);
                for (int y = 0; y < top; y++) {
                    if (light[column + y] > 1) {
                        queue.enqueue(column + y);
                    }
                }
                if (skyTop[c] == HEIGHT) {
                    continue;
                }

                int besideTop = 0;
                if (x > 0) {
                    besideTop = Math.max(besideTop, skyTop[c - 16]);
                }
                if (x < 15) {
                    besideTop = Math.max(besideTop, skyTop[c + 16]);
                }
                if (z > 0) {
                    besideTop = Math.max(besideTop, skyTop[c - 1]);
                }
                if (z < 15) {
                    besideTop = Math.max(besideTop, skyTop[c + 1]);
                }
                int start = Math.max(top, 1);
                int end = Math.min(besideTop, maxY);
                if (top <= 1) {
                    end = Math.max(end, Math.min(2, maxY));
                }
                for (int y = start; y < end; y++) {
                    queue.enqueue(column + y);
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
        seedAll(light, queue, maxY);
        fill(blocks, light, queue);
        pack(light, nibbles);
    }

    /** Queues every block below {@code maxY} whose light can reach a neighbour. */
    private static void seedAll(byte[] light, IntFifoQueue queue, int maxY) {
        for (int column = 0; column < light.length; column += HEIGHT) {
            for (int y = 0; y < maxY; y++) {
                if (light[column + y] > 1) {
                    queue.enqueue(column + y);
                }
            }
        }
    }

    /** Raises the neighbours of queued blocks, and theirs in turn, until the queue is empty. */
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
