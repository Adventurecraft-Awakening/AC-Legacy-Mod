package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.dom.BoolProperty;
import dev.adventurecraft.awakening.dom.IntProperty;
import dev.adventurecraft.awakening.dom.ObjectProperty;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleProperty;
import dev.adventurecraft.awakening.dom.StyleRule;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StyleBatchTest {

    static final BoolProperty OPTIONAL_FLAG = StyleProperty.ofOptionalBoolean("test-optional-flag");
    static final IntProperty SIZE = StyleProperty.ofInt("test-size", 9);
    static final ObjectProperty<String> NAME = StyleProperty.of("test-name", "none");

    /** Each kind of property, both with and without null. */
    static final StyleSchema ALL_KINDS =
        new StyleSchema(List.of(Style.BOLD, OPTIONAL_FLAG, Style.COLOR, SIZE, Style.LINK, NAME));

    static final StyleRule ALL_SET = StyleRule.of(Style.BOLD, true)
        .with(OPTIONAL_FLAG, false)
        .with(Style.COLOR, 0)
        .with(SIZE, 12)
        .with(Style.LINK, URI.create("file:/a"))
        .with(NAME, "b");

    static void assertInitial(StyleBatch batch, int row) {
        assertFalse(batch.get(row, Style.BOLD));
        assertTrue(batch.isNull(row, OPTIONAL_FLAG));
        assertTrue(batch.isNull(row, Style.COLOR));
        assertEquals(9, batch.get(row, SIZE));
        assertNull(batch.get(row, Style.LINK));
        assertEquals("none", batch.get(row, NAME));
    }

    static void assertAllSet(StyleBatch batch, int row) {
        assertTrue(batch.get(row, Style.BOLD));
        assertFalse(batch.isNull(row, OPTIONAL_FLAG));
        assertFalse(batch.get(row, OPTIONAL_FLAG));
        assertEquals(0, batch.get(row, Style.COLOR));
        assertEquals(12, batch.get(row, SIZE));
        assertEquals(URI.create("file:/a"), batch.get(row, Style.LINK));
        assertEquals("b", batch.get(row, NAME));
    }

    @Test
    void rowsKeepTheirValuesAsTheBatchGrows() {
        var batch = new StyleBatch(ALL_KINDS);
        int count = 150; // More than two words of bits.
        for (int i = 0; i < count; i++) {
            batch.add(i % 3 == 0 ? ALL_SET.resolve() : Style.INITIAL);
        }
        StyleBatch copy = batch.copy();
        batch.add(ALL_SET.resolve());
        assertEquals(count, copy.size());

        for (int i = 0; i < count; i++) {
            if (i % 3 == 0) {
                assertAllSet(copy, i);
            }
            else {
                assertInitial(copy, i);
            }
        }
    }

    @Test
    void aChangeInAnyColumnIsAnotherStyle() {
        var batch = new StyleBatch(ALL_KINDS);
        assertFalse(batch.endsWith(Style.INITIAL));
        batch.add(ALL_SET.resolve());
        assertTrue(batch.endsWith(ALL_SET.with(Style.LINK, URI.create("file:/a")).resolve()));
        for (StyleRule other : List.of(
            ALL_SET.with(Style.BOLD, false), ALL_SET.with(OPTIONAL_FLAG, true), ALL_SET.withNull(OPTIONAL_FLAG),
            ALL_SET.with(Style.COLOR, 1), ALL_SET.withNull(Style.COLOR), ALL_SET.with(SIZE, 9),
            ALL_SET.with(Style.LINK, URI.create("file:/b")), ALL_SET.withNull(Style.LINK), ALL_SET.with(NAME, "c")
        )) {
            assertFalse(batch.endsWith(other.resolve()), other.toString());
        }
        assertTrue(batch.endsWith(ALL_SET.with(Style.ITALIC, true).resolve())); // Not kept.
    }

    @Test
    void pushingARowGivesItsStyle() {
        var batch = new StyleBatch(ALL_KINDS);
        batch.add(ALL_SET.resolve());
        var f = new LayoutFormatter(ALL_KINDS);
        int pushed = batch.push(0, f);
        batch.add(f.style());
        assertAllSet(batch, 1);
        f.pop(pushed);
        batch.add(f.style());
        assertInitial(batch, 2);
    }

    @Test
    void readingANullValueOrAPropertyNotKeptThrows() {
        var batch = new StyleBatch(ALL_KINDS);
        batch.add(Style.INITIAL);
        assertThrows(IllegalStateException.class, () -> batch.get(0, Style.COLOR));
        assertThrows(IllegalStateException.class, () -> batch.get(0, OPTIONAL_FLAG));
        assertThrows(IllegalArgumentException.class, () -> batch.get(0, Style.ITALIC));
        assertThrows(IllegalArgumentException.class, () -> batch.isNull(0, Style.SHADOW_COLOR));
    }
}
