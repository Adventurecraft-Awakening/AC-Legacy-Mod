package dev.adventurecraft.awakening.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class JsonEscapeTest {

    static String escape(String value) {
        return JsonEscape.DEFAULT.translate(value).toString();
    }

    @Test
    void plainTextIsReturnedAsIs() {
        String text = "bfnrt BFNRT 09 _-.:/";
        assertSame(text, JsonEscape.DEFAULT.translate(text));
    }

    @Test
    void shortEscapes() {
        assertEquals("a\\nb\\rc\\td\\be\\ff", escape("a\nb\rc\td\be\ff"));
        assertEquals("a\\\"b\\\\c", escape("a\"b\\c"));
    }

    @Test
    void otherCharsAreUnicodeEscapes() {
        assertEquals("\\u00a7cred", escape("§cred"));
        assertEquals("\\u0000\\u001b\\u007f", escape("\0\033\177"));
        assertEquals("it\\u0027s \\u003cb\\u003e", escape("it's <b>"));
        assertEquals("\\u20ac", escape("\u20ac"));
        assertEquals("\\ud83d\\ude00", escape("\ud83d\ude00"));
    }
}
