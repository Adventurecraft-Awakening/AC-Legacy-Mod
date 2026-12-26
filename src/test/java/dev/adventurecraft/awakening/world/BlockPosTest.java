package dev.adventurecraft.awakening.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockPosTest {

    @Test
    void equalsNeedsEveryCoordinate() {
        var pos = new BlockPos(1, 2, 3);
        assertTrue(pos.equals(1, 2, 3));
        assertFalse(pos.equals(0, 2, 3));
        assertFalse(pos.equals(1, 0, 3));
        assertFalse(pos.equals(1, 2, 0));
    }

    /** Areas with both corners at 0, 0, 0 count as not set. */
    @Test
    void onlyTheOriginEqualsAllZero() {
        assertTrue(BlockPos.ZERO.equalsAll(0));
        assertFalse(new BlockPos(0, 64, 0).equalsAll(0));
        assertFalse(new BlockPos(0, 64, -5).equalsAll(0));
    }
}
