package dev.adventurecraft.awakening.world.level.chunk;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Converts a chunk's nibble layer between vanilla's flat layout and sections, as {@code DataLayer}
 * stores it (see {@code MixinDataLayer}).
 * <p>
 * A section is 16 heights of the layer: either one value for all its 4,096 blocks, or 2,048 bytes
 * indexed {@code x << 8 | z << 4 | (y & 15)}, two values per byte, the even index in the low
 * nibble. One column of a section is 8 bytes, as it is in the flat layout, where column
 * {@code x << 4 | z} of section {@code s} starts at byte {@code (x << 4 | z) << 6 | s << 3}. So
 * each column moves as one {@code long}.
 */
public final class NibbleSections {

    public static final int COUNT = ChunkLight.HEIGHT / 16;
    public static final int SECTION_BYTES = 16 * 16 * 16 / 2;

    private static final int COLUMNS = 16 * 16;
    private static final long REPEAT = 0x1111_1111_1111_1111L;
    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);

    private NibbleSections() {
    }

    /** The value of uniform section {@code s}, from the packed values of a layer (section {@code s} at bits {@code 4s}). */
    public static int uniformValue(int uniform, int s) {
        return (uniform >>> (s << 2)) & 15;
    }

    /** {@code value} for every section, packed. */
    public static int repeat(int value) {
        return (value & 15) * 0x1111_1111;
    }

    /**
     * Fills {@code sections} from the flat layer {@code src}: {@code null} where a section is one
     * value, else its values, in the array the section already had if any. Returns the uniform
     * sections' values, packed.
     */
    public static int fromFlat(byte[] src, byte[][] sections) {
        int uniform = 0;
        for (int s = 0; s < COUNT; s++) {
            int from = s << 3;
            long first = (long) LONGS.get(src, from);
            if (first == (first & 15) * REPEAT && isUniform(src, from, first)) {
                sections[s] = null;
                uniform |= (int) (first & 15) << (s << 2);
                continue;
            }
            byte[] section = sections[s];
            if (section == null) {
                section = new byte[SECTION_BYTES];
                sections[s] = section;
            }
            for (int c = 0; c < COLUMNS; c++) {
                LONGS.set(section, c << 3, (long) LONGS.get(src, c << 6 | from));
            }
        }
        return uniform;
    }

    private static boolean isUniform(byte[] src, int from, long value) {
        for (int c = 1; c < COLUMNS; c++) {
            if ((long) LONGS.get(src, c << 6 | from) != value) {
                return false;
            }
        }
        return true;
    }

    /** Writes the layer into {@code dst} in the flat layout. */
    public static void toFlat(byte[][] sections, int uniform, byte[] dst) {
        for (int s = 0; s < COUNT; s++) {
            int from = s << 3;
            byte[] section = sections[s];
            if (section == null) {
                long value = uniformValue(uniform, s) * REPEAT;
                for (int c = 0; c < COLUMNS; c++) {
                    LONGS.set(dst, c << 6 | from, value);
                }
            }
            else {
                for (int c = 0; c < COLUMNS; c++) {
                    LONGS.set(dst, c << 6 | from, (long) LONGS.get(section, c << 3));
                }
            }
        }
    }

    /** Writes column ({@code x}, {@code z}) into {@code dst} in the flat column layout: 64 bytes. */
    public static void columnToFlat(byte[][] sections, int uniform, int x, int z, byte[] dst) {
        int column = (x << 4 | z) << 3;
        for (int s = 0; s < COUNT; s++) {
            byte[] section = sections[s];
            long value = section == null ? uniformValue(uniform, s) * REPEAT : (long) LONGS.get(section, column);
            LONGS.set(dst, s << 3, value);
        }
    }

    /**
     * Writes heights {@code y0} to {@code y1} of the columns {@code x0} to {@code x1} and {@code z0}
     * to {@code z1} (exclusive) into {@code dst}, two values per byte as in a section: column
     * ({@code x}, {@code z}) from byte {@code at + (x - x0) * strideX + (z - z0) * strideZ}.
     * {@code y0} and {@code y1} must be even, so that each section's part of a column is whole bytes:
     * a uniform section's part is a byte pattern, and an expanded one's is copied from its column.
     */
    public static void copyColumns(
        byte[][] sections, int uniform, int x0, int z0, int x1, int z1, int y0, int y1,
        byte[] dst, int at, int strideX, int strideZ) {
        int y = y0;
        while (y < y1) {
            int s = y >> 4;
            int next = Math.min(y1, (s + 1) << 4);
            int bytes = (next - y) >> 1;
            int start = at + ((y - y0) >> 1);
            byte[] section = sections[s];
            if (section == null) {
                long value = uniformValue(uniform, s) * REPEAT;
                for (int x = x0; x < x1; x++) {
                    int i = start + (x - x0) * strideX;
                    for (int z = z0; z < z1; z++, i += strideZ) {
                        fill(dst, i, bytes, value);
                    }
                }
            }
            else {
                int from = (y & 15) >> 1;
                for (int x = x0; x < x1; x++) {
                    int i = start + (x - x0) * strideX;
                    for (int z = z0; z < z1; z++, i += strideZ) {
                        copy(section, (x << 4 | z) << 3 | from, dst, i, bytes);
                    }
                }
            }
            y = next;
        }
    }

    private static void fill(byte[] dst, int i, int bytes, long value) {
        if (bytes == 8) {
            LONGS.set(dst, i, value);
            return;
        }
        for (int k = 0; k < bytes; k++) {
            dst[i + k] = (byte) value;
        }
    }

    private static void copy(byte[] src, int from, byte[] dst, int i, int bytes) {
        if (bytes == 8) {
            LONGS.set(dst, i, (long) LONGS.get(src, from));
            return;
        }
        for (int k = 0; k < bytes; k++) {
            dst[i + k] = src[from + k];
        }
    }

    /** How many of {@code sections} are expanded (not null). */
    public static int countExpanded(byte[][] sections) {
        int count = 0;
        for (byte[] section : sections) {
            if (section != null) {
                count++;
            }
        }
        return count;
    }

    /** A new expanded section holding {@code value} everywhere. */
    public static byte[] expand(int value) {
        byte[] section = new byte[SECTION_BYTES];
        Arrays.fill(section, (byte) ((value & 15) * 0x11));
        return section;
    }
}
