package dev.adventurecraft.awakening.layout;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IntRectTest {

    static final IntRect OUTER = new IntRect(2, 3, 10, 20);

    @Test
    void containsRectsInsideAndOnTheEdges() {
        assertTrue(OUTER.contains(OUTER));
        assertTrue(OUTER.contains(new IntRect(5, 5, 1, 1)));
        assertTrue(OUTER.contains(new IntRect(12, 23, 0, 0)));
    }

    @Test
    void doesNotContainRectsThatStickOut() {
        assertFalse(OUTER.contains(new IntRect(1, 3, 10, 20)));
        assertFalse(OUTER.contains(new IntRect(2, 2, 10, 20)));
        assertFalse(OUTER.contains(new IntRect(3, 3, 10, 20)));
        assertFalse(OUTER.contains(new IntRect(2, 4, 10, 20)));
        assertFalse(OUTER.contains(new IntRect(13, 3, 0, 0)));
    }

    @Test
    void doesNotContainNegativeSizes() {
        assertFalse(OUTER.contains(new IntRect(5, 5, -1, 1)));
        assertFalse(OUTER.contains(new IntRect(5, 5, 1, -1)));
    }

    @Test
    void sizeThatOverflowsIsOutside() {
        assertFalse(OUTER.contains(new IntRect(5, 5, Integer.MAX_VALUE, 1)));
        assertFalse(OUTER.contains(new IntRect(5, 5, 1, Integer.MAX_VALUE)));
    }
}
