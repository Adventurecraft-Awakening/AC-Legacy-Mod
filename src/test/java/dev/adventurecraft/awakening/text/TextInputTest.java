package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextInputTest {

    @Test
    void allowsFormatCodesButNoControlChars() {
        assertTrue(TextInput.isAllowed('§'));
        assertTrue(TextInput.isAllowed('a'));
        assertFalse(TextInput.isAllowed('\0'));
        assertFalse(TextInput.isAllowed('\t'));
        assertFalse(TextInput.isAllowed('\n'));
    }

    /** A single other char gets the player disconnected. */
    @Test
    void vanillaServersGetOnlyTheirChars() {
        assertEquals("_a _b_ c d_é_'_", TextInput.toVanillaChat("§a\r\n`b`\n\n\tc d→é’'😀").toString());
    }

    @Test
    void codesDoNotCount() {
        assertEquals("§40123456§a789abcde§b", TextInput.cutWithoutCodes("§40123456§a789abcde§bf", 15));
        assertEquals(2, TextInput.lengthWithoutCodes("ab§"));
    }

    /** Maps depend on these cells, which differ from vanilla's from 176 to 255. */
    @Test
    void charsKeepTheCellsOfAdventureCraft() {
        assertEquals(156, ExTextRenderer.getCharIndex('£'));
        assertEquals(159, ExTextRenderer.getCharIndex('ƒ')); // As in the signatures of functions.
        assertEquals(26, ExTextRenderer.getCharIndex('→'));
        assertEquals(21, ExTextRenderer.getCharIndex('§'));
        assertEquals(-1, ExTextRenderer.getCharIndex('€'));
        for (int ch = 176; ch < 256; ch++) {
            assertEquals(ch, ExTextRenderer.getCharIndex(ch));
        }
    }
}
