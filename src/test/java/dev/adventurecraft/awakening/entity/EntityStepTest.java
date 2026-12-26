package dev.adventurecraft.awakening.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EntityStepTest {

    /** The same expression as in Entity.move. */
    static double vanillaOffset(double feetY) {
        return feetY - (int) feetY;
    }

    static double offset(double groundY, double feetY) {
        return EntityStep.limitOffset(vanillaOffset(feetY), feetY - groundY);
    }

    @Test
    void limitsStepsWithinOneBlock() {
        assertEquals(0.375, offset(64.5, 64.875)); // Slab to soul sand.
        assertEquals(0.0625, offset(64.5, 64.5625)); // Slab to bed.
        assertEquals(0.3125, offset(64.1875, 64.5)); // Trapdoor to slab.
    }

    @Test
    void keepsStepsFromFullBlocksAndSlabs() {
        for (int y = 0; y < 128; y++) {
            assertEquals(0.5, offset(y, y + 0.5)); // Full block to slab or stair.
            assertEquals(0.0, offset(y + 0.5, y + 1.0)); // Slab or stair to full block.
            assertEquals(0.375, offset(y + 0.875, y + 1.375)); // Across a block boundary.
        }
    }

    @Test
    void keepsVanillaOffsetWithoutClimb() {
        assertEquals(vanillaOffset(64.4), offset(64.5, 64.4));
    }

    @Test
    void keepsNegativeOffsetsBelowZero() {
        // The cast rounds towards zero, and the caller ignores offsets that are not positive.
        assertEquals(-0.125, offset(-0.5, -0.125));
        assertEquals(-0.5, offset(-1.0, -0.5));
    }
}
