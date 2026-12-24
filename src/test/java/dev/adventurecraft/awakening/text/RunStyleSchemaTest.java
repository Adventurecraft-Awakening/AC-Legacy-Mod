package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.dom.BoolProperty;
import dev.adventurecraft.awakening.dom.IntProperty;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleProperty;
import dev.adventurecraft.awakening.dom.StyleRule;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunStyleSchemaTest {

    static final BoolProperty OPTIONAL_FLAG = StyleProperty.ofOptionalBoolean("test-optional-flag");
    static final IntProperty SIZE = StyleProperty.ofInt("test-size", 9);

    /** Each kind of property: a non-null bool, an optional bool, an optional int and a non-null int. */
    static final RunStyleSchema ALL_KINDS =
        new RunStyleSchema(List.of(Style.BOLD, OPTIONAL_FLAG, Style.COLOR, SIZE));

    static IntList encode(RunStyleSchema schema, Style style) {
        var out = new IntArrayList();
        schema.encode(style, out);
        return out;
    }

    static RunStyle decode(RunStyleSchema schema, IntList encoded) {
        var style = new RunStyle(schema);
        assertEquals(encoded.size(), style.decode(encoded.toIntArray(), 0));
        return style;
    }

    @Test
    void initialStyleIsOneInt() {
        IntList encoded = encode(ALL_KINDS, Style.INITIAL);
        assertEquals(IntList.of(0), encoded);

        RunStyle style = decode(ALL_KINDS, encoded);
        assertFalse(style.get(Style.BOLD));
        assertTrue(style.isNull(OPTIONAL_FLAG));
        assertTrue(style.isNull(Style.COLOR));
        assertEquals(9, style.get(SIZE));
    }

    @Test
    void eachKindRoundTrips() {
        Style input = StyleRule.of(Style.BOLD, true)
            .with(OPTIONAL_FLAG, false)
            .with(Style.COLOR, 0x123456)
            .with(SIZE, 12)
            .resolve();
        IntList encoded = encode(ALL_KINDS, input);
        // The bool that cannot be null is only a bit; the others carry an int each.
        assertEquals(IntList.of(0b1111, 0, 0x123456, 12), encoded);

        RunStyle style = decode(ALL_KINDS, encoded);
        assertTrue(style.get(Style.BOLD));
        assertFalse(style.isNull(OPTIONAL_FLAG));
        assertFalse(style.get(OPTIONAL_FLAG));
        assertEquals(0x123456, style.get(Style.COLOR));
        assertEquals(12, style.get(SIZE));
    }

    @Test
    void nonNullIntAtItsInitialValueIsNotEncoded() {
        assertEquals(IntList.of(0), encode(ALL_KINDS, StyleRule.of(SIZE, 9).resolve()));
    }

    @Test
    void readingANullValueThrows() {
        RunStyle style = decode(ALL_KINDS, IntList.of(0));
        assertThrows(IllegalStateException.class, () -> style.get(Style.COLOR));
        assertThrows(IllegalStateException.class, () -> style.get(OPTIONAL_FLAG));
    }

    @Test
    void readingAPropertyNotKeptThrows() {
        RunStyle style = decode(ALL_KINDS, IntList.of(0));
        assertThrows(IllegalArgumentException.class, () -> style.get(Style.ITALIC));
        assertThrows(IllegalArgumentException.class, () -> style.isNull(Style.SHADOW_COLOR));
    }

    @Test
    void keepsUpTo32Properties() {
        var properties = new ArrayList<IntProperty>();
        for (int i = 0; i < RunStyleSchema.MAX_PROPERTIES; i++) {
            properties.add(StyleProperty.ofOptionalInt("test-int-" + i));
        }
        var schema = new RunStyleSchema(properties);

        // Set the first and the last, whose bit is the sign bit.
        StyleRule rule = StyleRule.of(properties.getFirst(), 100).with(properties.getLast(), 131);
        IntList encoded = encode(schema, rule.resolve());
        assertEquals(IntList.of(1 | 1 << 31, 100, 131), encoded);

        RunStyle style = decode(schema, encoded);
        assertEquals(100, style.get(properties.getFirst()));
        assertEquals(131, style.get(properties.getLast()));
        assertTrue(style.isNull(properties.get(1)));

        properties.add(StyleProperty.ofOptionalInt("test-int-33"));
        assertThrows(IllegalArgumentException.class, () -> new RunStyleSchema(properties));
    }

    @Test
    void rejectsObjectPropertiesAndDuplicates() {
        assertThrows(IllegalArgumentException.class, () -> new RunStyleSchema(List.of(Style.NUMBER_FORMAT)));
        assertThrows(IllegalArgumentException.class, () -> new RunStyleSchema(List.of(Style.BOLD, Style.BOLD)));
    }
}
