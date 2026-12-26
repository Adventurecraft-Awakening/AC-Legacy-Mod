package dev.adventurecraft.awakening.extension.world.level.chunk;

import dev.adventurecraft.awakening.util.NibbleBuffer;
import net.minecraft.world.level.chunk.DataLayer;

/**
 * Whole-layer and column access to a chunk's nibble layer (meta, sky light or block light), so that
 * no caller depends on how the layer stores its values. The flat layout is vanilla's: 16,384 bytes,
 * index {@code x << 11 | z << 7 | y}, two values per byte, the even index in the low nibble.
 */
public interface ExDataLayer {

    /** Bytes of a layer in the flat layout. */
    int FLAT_BYTES = 16 * 16 * 128 / 2;

    /** Bytes of one column in the flat layout: 128 values. */
    int COLUMN_BYTES = 128 / 2;

    /** Passed to {@code new DataLayer(byte[])}, makes a layer of all 0 without a flat array. */
    byte[] NO_DATA = new byte[0];

    /** A new layer of all 0. */
    static DataLayer createEmpty() {
        return new DataLayer(NO_DATA);
    }

    /** Copies the whole layer into {@code dst} in the flat layout. */
    void ac$copyFlat(byte[] dst);

    /** Replaces the whole layer with {@code src}, in the flat layout. The layer does not keep {@code src}. */
    void ac$setFlat(byte[] src);

    /** Sets every value of the layer to {@code value}. */
    void ac$fill(int value);

    /** Puts the {@code n} values of column ({@code x}, {@code z}) from {@code y0} up into {@code dst}. */
    void ac$copyColumn(int x, int z, int y0, int n, NibbleBuffer dst);

    /**
     * Puts heights {@code y0} to {@code y1} (exclusive, within 0-128) of the columns {@code x0} to
     * {@code x1} and {@code z0} to {@code z1} (exclusive) into {@code dst}, column ({@code x},
     * {@code z}) from index {@code dstIndex + (x - x0) * strideX + (z - z0) * strideZ}.
     */
    void ac$copyColumns(
        int x0, int z0, int x1, int z1, int y0, int y1,
        NibbleBuffer dst, int dstIndex, int strideX, int strideZ);

    /** Copies column ({@code x}, {@code z}) into {@code dst} in the flat layout: {@link #COLUMN_BYTES} bytes. */
    void ac$copyColumnBytes(int x, int z, byte[] dst);

    /** Bytes of values the layer holds, without array headers. */
    long ac$bytes();
}
