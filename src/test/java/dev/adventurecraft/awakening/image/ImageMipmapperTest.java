package dev.adventurecraft.awakening.image;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.IntBuffer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class ImageMipmapperTest {

    /** The texture manager sizes its shared buffer to exactly this many pixels. */
    private static int chainSize(int width, int height) {
        int maxLevel = ImageMipmapper.clampLevel(width, height, Integer.MAX_VALUE);
        return ImageMipmapper.getPixelOffset(width, height, maxLevel + 1);
    }

    @ParameterizedTest
    @CsvSource({"1,1", "16,16", "64,32", "32,64", "16,1", "1,16", "7,5", "5,12", "176,166"})
    void generateStaysInsideTheChain(int width, int height) {
        IntBuffer buffer = IntBuffer.allocate(chainSize(width, height));
        assertDoesNotThrow(() -> ImageMipmapper.generate(buffer, width, height, 1, Integer.MAX_VALUE));
    }

    @Test
    void chainIsAThirdLargerThanTheImage() {
        assertEquals(5_592_405, chainSize(2048, 2048));
        assertEquals(89_478_485, chainSize(8192, 8192));
    }
}
