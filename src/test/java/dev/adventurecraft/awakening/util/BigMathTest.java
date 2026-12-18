package dev.adventurecraft.awakening.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BigMathTest {

    static String significant(double value, int digits) {
        var builder = new StringBuilder();
        BigMath.appendSignificant(builder, value, digits);
        return builder.toString();
    }

    @Test
    void roundsAwayFloatNoise() {
        // Values from a player's NBT.
        assertEquals("119.62", significant(119.62000000476837, 6));
        assertEquals("3354.4", significant(3354.4022803442963, 6));
        assertEquals("19504.4", significant(19504.41052850102, 6));
        assertEquals("-0.0784", significant(-0.07840000152587891, 6));
        assertEquals("236.085", significant(236.08458f, 6));
        assertEquals("7.19171", significant(7.1917067f, 6));
    }

    @Test
    void usesDoubleToStringNotation() {
        assertEquals("20.0", significant(20.0, 6));
        assertEquals("0.001", significant(0.001, 6));
        assertEquals("1.0E-4", significant(0.0001, 6));
        assertEquals("2.78403E-6", significant(2.78403126250795E-6, 6));
        assertEquals("-6.16554E-6", significant(-6.165541213346489E-6, 6));
        assertEquals("1.0E7", significant(1.0E7, 6));
        assertEquals("1.23457E7", significant(12345678.9, 6));
        // Rounding up crosses into E notation.
        assertEquals("1.0E7", significant(9999999.6, 6));
        // Digits left of the point round too.
        assertEquals("-3510930.0", significant(-3510931.1391968857, 6));
    }

    @Test
    void specialValuesStayAsTheyAre() {
        assertEquals("0.0", significant(0.0, 6));
        assertEquals("-0.0", significant(-0.0, 6));
        assertEquals("NaN", significant(Double.NaN, 6));
        assertEquals("-Infinity", significant(Double.NEGATIVE_INFINITY, 6));
    }

    @Test
    void digitsMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> significant(1.5, 0));
    }
}
