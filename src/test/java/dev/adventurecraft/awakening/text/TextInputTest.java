package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextInputTest {

    /** Pastes into a sign and checks its lines and the line reached. */
    static void check(String[] lines, int index, String text, int expectedIndex, String... expected) {
        assertEquals(expectedIndex, TextInput.paste(lines, index, 15, text));
        assertArrayEquals(expected, lines);
    }

    @Test
    void allowsFormatCodesButNoControlChars() {
        assertTrue(TextInput.isAllowed('§'));
        assertTrue(TextInput.isAllowed('a'));
        assertFalse(TextInput.isAllowed('\0'));
        assertFalse(TextInput.isAllowed('\t'));
        assertFalse(TextInput.isAllowed('\n'));
    }

    @Test
    void pasteAppendsToTheLine() {
        check(new String[] { "", "ab", "", "" }, 1, "§4c\td", 1, "", "ab§4cd", "", "");
    }

    @Test
    void pasteCutsLongLines() {
        check(new String[] { "abc", "", "", "" }, 0, "0123456789abcdef\nx", 1, "abc0123456789ab", "x", "", "");
    }

    @Test
    void pasteMovesDownAtLineBreaks() {
        check(new String[] { "", "", "", "" }, 0, "a\r\n\nb\n", 2, "a", "", "b", "");
    }

    @Test
    void pasteStopsAtTheLastLine() {
        check(new String[] { "", "", "", "" }, 2, "a\nb\nc", 3, "", "", "a", "b");
    }

    @Test
    void pasteOfNothingChangesNothing() {
        check(new String[] { "a", "", "", "" }, 0, "", 0, "a", "", "", "");
        check(new String[] { "a", "", "", "" }, 3, "\n", 3, "a", "", "", "");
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
