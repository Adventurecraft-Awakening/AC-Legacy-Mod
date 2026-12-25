package dev.adventurecraft.awakening.util;

import dev.adventurecraft.awakening.text.TextBuffer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HexConvertTest {

    @Test
    void hex2WritesTheHighDigitFirst() {
        for (int i = 0; i < 256; i++) {
            var lower = new StringBuilder();
            HexConvert.appendHex2((byte) i, TextBuffer.of(lower), HexConvert.CASING_LOWER);
            assertEquals(String.format("%02x", i), lower.toString());

            var upper = new StringBuilder();
            HexConvert.appendHex2((byte) i, TextBuffer.of(upper), HexConvert.CASING_UPPER);
            assertEquals(String.format("%02X", i), upper.toString());
        }
    }

    @Test
    void hex4WritesTheHighByteFirst() {
        for (int i : new int[] {0, 1, 0xa7, 0x1234, 0x7fff, 0x8000, 0xabcd, 0xffff}) {
            var output = new StringBuilder();
            HexConvert.appendHex4((short) i, TextBuffer.of(output), HexConvert.CASING_LOWER);
            assertEquals(String.format("%04x", i), output.toString());
        }
    }
}
