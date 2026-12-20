package dev.adventurecraft.awakening.world.level.chunk;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;

/**
 * Finds the sections of a chunk whose block ids are all air (0). A section is 16 heights of the
 * chunk; in vanilla's flat layout (index {@code x << 11 | z << 7 | y}) its part of a column is 16
 * consecutive bytes.
 */
public final class AirSections {

    public static final int COUNT = ChunkLight.HEIGHT / 16;

    private static final int COLUMNS = 16 * 16;
    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);

    private AirSections() {
    }

    /** Bit {@code s} set where section {@code s} (heights {@code 16s} to {@code 16s + 15}) is all air. */
    public static int find(byte[] blocks) {
        int mask = 0;
        for (int s = 0; s < COUNT; s++) {
            if (isAir(blocks, s << 4)) {
                mask |= 1 << s;
            }
        }
        return mask;
    }

    private static boolean isAir(byte[] blocks, int y0) {
        for (int column = 0; column < COLUMNS; column++) {
            int i = column << 7 | y0;
            if (((long) LONGS.get(blocks, i) | (long) LONGS.get(blocks, i + 8)) != 0) {
                return false;
            }
        }
        return true;
    }
}
