package dev.adventurecraft.awakening.image;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RgbaTest {

    @Test
    void scalesColorsButNotAlpha() {
        int color = Rgba.fromRgba8(200, 100, 0, 128);
        assertEquals(Rgba.fromRgba8(100, 50, 0, 128), Rgba.scale(color, 0.5F));
        assertEquals(Rgba.fromRgba8(255, 200, 0, 128), Rgba.scale(color, 2));
        assertEquals(Rgba.fromRgba8(200, 50, 0, 128), Rgba.scale(color, 1, 0.5F, 1));
    }
}
