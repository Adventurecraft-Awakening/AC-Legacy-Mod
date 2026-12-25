package dev.adventurecraft.awakening.nbt;

import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NodeBuilderTagVisitorTest {

    static String display(String value) {
        var visitor = new NodeBuilderTagVisitor(false);
        // Not visit(Tag), which casts to an interface that only exists on tags in the game.
        visitor.visit(new StringTag(value));
        return visitor.build().getString();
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
