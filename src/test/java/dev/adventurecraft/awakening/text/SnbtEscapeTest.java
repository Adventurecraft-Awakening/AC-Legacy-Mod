package dev.adventurecraft.awakening.text;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SnbtEscapeTest {

    static String escape(String value) {
        var output = new StringBuilder();
        SnbtEscape.escape(value, TextBuffer.of(output));
        return output.toString();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "plain", "§cred", "it's <b> & `x` + 1", "é", "\u20ac", "\ud83d\ude00"})
    void readableTextStays(String text) {
        assertEquals(text, escape(text));
    }

    @Test
    void quotesAndBackslashesAreEscaped() {
        assertEquals("\\\"a\\\\b\\\"", escape("\"a\\b\""));
    }

    @Test
    void controlCharsAreEscaped() {
        assertEquals("a\\nb\\rc\\td\\be\\ff", escape("a\nb\rc\td\be\ff"));
        assertEquals("\\u0000\\u001b\\u007f\\u0085", escape("\0\033\177\u0085"));
    }

    @Test
    void unpairedSurrogatesAreEscaped() {
        assertEquals("a\\ud83d", escape("a\ud83d"));
        assertEquals("\\ude00\\ud83db", escape("\ude00\ud83db"));
        assertEquals("\\ud83d\ud83d\ude00", escape("\ud83d\ud83d\ude00"));
    }

    @Test
    void unreadableCharsAreEscaped() {
        var output = new StringBuilder();
        SnbtEscape.escape("a\"é\ud83d\ude00b", TextBuffer.of(output), codePoint -> codePoint < 0x80);
        assertEquals("a\\\"\\u00e9\\ud83d\\ude00b", output.toString());
    }
}
