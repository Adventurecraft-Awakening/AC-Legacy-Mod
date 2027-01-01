package dev.adventurecraft.awakening.client.gui.components;

import dev.adventurecraft.awakening.client.gui.EditSelection;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SignBoxTest {

    /** Pastes over a part of the text, and checks the lines and the caret. */
    static void check(String[] lines, int start, int end, String text, int line, int column, String... expected) {
        var box = new SignBox(lines, false);
        box.caretLine(); // Finds the lines, which the edit must do again.
        box.replace(start, end, text);
        assertArrayEquals(expected, lines);
        assertEquals(line + ":" + column, box.caretLine() + ":" + box.caretColumn());
    }

    @Test
    void pasteSplitsAndReplacesLines() {
        check(new String[] { "ab", "cd", "", "" }, 1, 1, "x\r\n§4y\t", 1, 3, "ax", "§4yb", "cd", "");
        check(new String[] { "ab", "cd", "ef", "gh" }, 1, 7, "x", 0, 2, "axf", "gh", "", "");
    }

    @Test
    void pasteStopsWhereLinesAreFull() {
        check(new String[] { "abc", "", "", "" }, 3, 3, "0123456789abcdef\nx", 1, 1, "abc0123456789ab", "x", "", "");
        check(new String[] { "0123456789abcde", "", "", "" }, 5, 5, "X\nY", 1, 1, "01234X", "Y56789abcde", "", "");
        check(new String[] { "", "", "a", "" }, 3, 3, "\nb\nc", 3, 1, "", "", "a", "b");
    }

    @Test
    void linesThatDoNotFitAreNotJoined() {
        String[] lines = { "§a0123456789", "abcdef", "", "" };
        var box = new SignBox(lines, false);
        box.expandSelection(new EditSelection(13), -1);
        assertFalse(box.deleteSelection());
        assertArrayEquals(new String[] { "§a0123456789", "abcdef", "", "" }, lines);
    }

    /** Vanilla servers refuse the whole line otherwise. */
    @Test
    void serversGetNoCodes() {
        String[] lines = { "", "", "", "" };
        new SignBox(lines, true).append("§a0123456789abcdef");
        assertEquals("a0123456789abcd", lines[0]);
    }

    /** Such as from scripts or an editor of saves. */
    @Test
    void oddLinesCanOnlyGetShorter() {
        String[] lines = { "0123456789abcdefgh", "a\nb", "", "" };
        var box = new SignBox(lines, false);
        box.append("0123456789abcdef");
        assertArrayEquals(new String[] { "0123456789abcdefgh", "a b0123456789ab", "", "" }, lines);
        box.replace(0, 1, "");
        box.replace(0, 0, "xy");
        assertArrayEquals(new String[] { "123456789abcdefgh", "a b0123456789ab", "", "" }, lines);
    }
}
