package dev.adventurecraft.awakening.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NibbleBufferTest {

    /** Storage blocks convert old metadata value by value, save the array, and load it in bulk. */
    private static void assertArrayKeepsValues(int length) {
        NibbleBuffer converted = NibbleBuffer.allocate(length);
        for (int i = 0; i < length; i++) {
            converted.put((byte) (i * 7 & 0xF));
        }

        NibbleBuffer loaded = NibbleBuffer.allocate(length);
        loaded.put(converted.array(), 0, length);
        for (int i = 0; i < length; i++) {
            assertEquals(i * 7 & 0xF, loaded.get(i));
        }
    }

    @Test
    void arrayKeepsConvertedValues() {
        assertArrayKeepsValues(1);
        assertArrayKeepsValues(30);
        assertArrayKeepsValues(45);
    }
}
