package dev.adventurecraft.awakening.nbt;

import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NodeBuilderTagVisitorTest {

    static String display(String value) {
        var visitor = new NodeBuilderTagVisitor(false);
        // Not visit(Tag), which casts to an interface that only exists on tags in the game.
        visitor.visit(new StringTag(value));
        return visitor.build().getString();
    }

    static String displayList(boolean pretty, int size, IntFunction<Tag> item) {
        var list = new ListTag();
        for (int i = 0; i < size; i++) {
            list.add(item.apply(i));
        }
        var visitor = new NodeBuilderTagVisitor(pretty);
        visitor.visit(list);
        return visitor.build().getString();
    }

    @Test
    void longListsAreFolded() {
        assertTrue(displayList(false, 128, LongTag::new).endsWith(",127L]"));
        assertTrue(displayList(false, 129, LongTag::new).endsWith(",127L,<...>]"));
    }

    @Test
    void allButShortListsOfNumbersAreWrapped() {
        assertEquals("[0L, 1L]", displayList(true, 2, LongTag::new));
        assertEquals("[\n  \"a\",\n  \"a\"\n]", displayList(true, 2, i -> new StringTag("a")));
        assertEquals(7, displayList(true, 7, LongTag::new).split(", ").length);
        assertEquals(10, displayList(true, 8, LongTag::new).lines().count());
        assertTrue(displayList(true, 129, LongTag::new).endsWith("\n  127L,\n  <...>\n]"));
    }

    @Test
    void charsTheFontDrawsStay() {
        assertEquals("\"it's <b> & ÄÖÜßäöü £\"", display("it's <b> & ÄÖÜßäöü £"));
    }

    @Test
    void colorCodesStay() {
        assertEquals("\"§cred\"", display("§cred"));
    }

    @Test
    void charsWithoutAGlyphAreEscaped() {
        assertEquals("\"\\u00e9 \\u20ac \\ud83d\\ude00\"", display("é \u20ac \ud83d\ude00"));
    }
}
