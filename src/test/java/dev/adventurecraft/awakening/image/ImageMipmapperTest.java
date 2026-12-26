package dev.adventurecraft.awakening.image;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.IntBuffer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class ImageMipmapperTest {

    @ParameterizedTest
    @CsvSource({"1,1", "16,16", "64,32", "32,64", "16,1", "1,16", "7,5", "5,12", "176,166"})
    void generateStaysInsideTheChain(int width, int height) {
        IntBuffer buffer = IntBuffer.allocate(ImageMipmapper.getChainSize(width, height));
        assertDoesNotThrow(() -> ImageMipmapper.generate(buffer, width, height, 1, Integer.MAX_VALUE));
    }

    @Test
    void chainIsAThirdLargerThanTheImage() {
        assertEquals(5_592_405, ImageMipmapper.getChainSize(2048, 2048));
        assertEquals(89_478_485, ImageMipmapper.getChainSize(8192, 8192));
    }
}
