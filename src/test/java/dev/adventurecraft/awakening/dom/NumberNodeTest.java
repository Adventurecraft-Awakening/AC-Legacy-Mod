package dev.adventurecraft.awakening.dom;

import org.junit.jupiter.api.Test;

import java.text.NumberFormat;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NumberNodeTest {

    static final StyleRule SIX_DIGITS = StyleRule.of(NumberNode.SIGNIFICANT_DIGITS, 6);

    @Test
    void styleRoundsFloatsOnly() {
        assertEquals("119.62", NumberNode.of(119.62000000476837).withStyle(SIX_DIGITS).getString());
        assertEquals("25.95", NumberNode.of(25.94999f).withStyle(SIX_DIGITS).getString());
        assertEquals("123456789", NumberNode.of(123456789).withStyle(SIX_DIGITS).getString());
    }

    @Test
    void toStringShowsTheType() {
        assertEquals("f64(119.62000000476837)", NumberNode.of(119.62000000476837).toString());
        assertEquals("i8(5)", NumberNode.of((byte) 5).toString());
    }

    @Test
    void withoutTheStyleAllDigitsShow() {
        assertEquals("119.62000000476837", NumberNode.of(119.62000000476837).getString());
    }

    @Test
    void numberFormatGoesFirst() {
        var format = NumberFormat.getIntegerInstance(Locale.ROOT);
        StyleRule rule = SIX_DIGITS.with(Style.NUMBER_FORMAT, format);
        assertEquals("120", NumberNode.of(119.62000000476837).withStyle(rule).getString());
        assertEquals("123,456,789", NumberNode.of(123456789).withStyle(rule).getString());
    }

    @Test
    void prefixWrapsTheRoundedValue() {
        StyleRule rule = StyleRule.of(NumberNode.PREFIX, true).with(NumberNode.SIGNIFICANT_DIGITS, 6);
        assertEquals("f64(119.62)", NumberNode.of(119.62000000476837).withStyle(rule).getString());
    }
}
