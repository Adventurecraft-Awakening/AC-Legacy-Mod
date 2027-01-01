package dev.adventurecraft.awakening.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GLUtilTest {

    @Test
    void negativeNormalKeepsToItsByte() {
        // 0.7071 * 127 is 89, which is 0x59, and 0xA7 if negative.
        assertEquals(0x0059A7, GLUtil.packByteNormal(-0.7071F, 0.7071F, 0.0F));
    }
}
