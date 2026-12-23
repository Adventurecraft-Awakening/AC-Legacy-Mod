package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.chat.ChatFormat;
import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleRule;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TextLayoutTest {

    static final int RED = ChatFormat.RED.color();
    static final int GREEN = ChatFormat.GREEN.color();

    static final RunStyleSchema SCHEMA =
        new RunStyleSchema(List.of(Style.COLOR, Style.SHADOW_COLOR, Style.BOLD, Style.ITALIC));
    static final int COLOR_BIT = 1;
    static final int BOLD_BIT = 1 << 2;

    static final int[] PLAIN = {0};
    static final int[] RED_STYLE = {COLOR_BIT, RED};

    static TextLayout layout(Node node) {
        return TextLayout.of(node, SCHEMA);
    }

    /** Each span as its text and decoded style. */
    static List<String> spans(TextLayout layout) {
        var spans = new ArrayList<String>();
        var style = new RunStyle(SCHEMA);
        for (int i = 0; i < layout.spanCount(); i++) {
            String text = layout.text().substring(layout.spanStart(i), layout.spanEnd(i));
            spans.add(text + " " + layout.spanStyle(i, style));
        }
        return spans;
    }

    /** A span as {@link #spans} gives it, from a style's encoding. */
    static String span(String text, int... encoded) {
        var style = new RunStyle(SCHEMA);
        assertEquals(encoded.length, style.decode(encoded, 0));
        return text + " " + style;
    }

    @Test
    void plainTextIsOneSpan() {
        TextLayout layout = layout(Node.text("hello"));
        assertEquals("hello", layout.text());
        assertEquals(List.of(span("hello", PLAIN)), spans(layout));
    }

    @Test
    void emptyTextHasNoSpans() {
        TextLayout layout = layout(Node.EMPTY);
        assertEquals("", layout.text());
        assertEquals(0, layout.spanCount());
    }

    @Test
    void runsWithEqualStylesShareASpan() {
        StyleRule red = ChatFormat.RED.toStyle();
        Node node = ListNode.of(Node.text("a"), Node.text("b", red), Node.text("c", red), Node.text("d"));
        assertEquals(
            List.of(span("a", PLAIN), span("bc", RED_STYLE), span("d", PLAIN)),
            spans(layout(node))
        );
    }

    @Test
    void anyRgbColor() {
        int color = 0x123456;
        TextLayout layout = layout(Node.text("x", StyleRule.of(Style.COLOR, color)));
        assertEquals(color, layout.spanStyle(0, new RunStyle(SCHEMA)).get(Style.COLOR));
    }

    @Test
    void codesBecomeSpansAndLeaveTheText() {
        TextLayout layout = layout(Node.text("a§cb§rc"));
        assertEquals("abc", layout.text());
        assertEquals(List.of(span("a", PLAIN), span("b", RED_STYLE), span("c", PLAIN)), spans(layout));
    }

    @Test
    void codesEndWithTheirRun() {
        Node node = ListNode.of(Node.text("§ca"), Node.text("b"));
        assertEquals(List.of(span("a", RED_STYLE), span("b", PLAIN)), spans(layout(node)));
    }

    @Test
    void resetReturnsToTheRunsStyle() {
        Node node = Node.text("a§ab§rc", ChatFormat.RED.toStyle());
        int[] green = {COLOR_BIT, GREEN};
        assertEquals(
            List.of(span("a", RED_STYLE), span("b", green), span("c", RED_STYLE)),
            spans(layout(node))
        );
    }

    @Test
    void colorCodeKeepsTheRunsFormats() {
        TextLayout layout = layout(Node.text("§ca", StyleRule.of(Style.BOLD, true)));
        assertEquals(List.of(span("a", COLOR_BIT | BOLD_BIT, RED)), spans(layout));
    }

    @Test
    void otherCodesAreWhite() {
        int[] white = {COLOR_BIT, ChatFormat.WHITE.color()};
        assertEquals(List.of(span("a", PLAIN), span("b", white)), spans(layout(Node.text("a§zb"))));
        assertEquals(List.of(span("a", PLAIN), span("b", white)), spans(layout(Node.text("a§lb"))));
    }

    @Test
    void loneSectionSignAtTheEndIsDropped() {
        // Kept, it would form "§c" with the next run.
        Node node = ListNode.of(Node.text("a§"), Node.text("cb"));
        assertEquals(List.of(span("acb", PLAIN)), spans(layout(node)));
    }

    @Test
    void legacyCodesHoldUntilReset() {
        Node node = ChatFormat.parseLegacy("§cred §agreen§r plain");
        int[] green = {COLOR_BIT, GREEN};
        assertEquals(
            List.of(span("red ", RED_STYLE), span("green", green), span(" plain", PLAIN)),
            spans(layout(node))
        );
    }

    @Test
    void onlyKeptPropertiesStartSpans() {
        var colorOnly = new RunStyleSchema(List.of(Style.COLOR));
        Node node = ListNode.of(Node.text("a", StyleRule.of(Style.BOLD, true)), Node.text("b"), Node.text("§cc"));
        TextLayout layout = TextLayout.of(node, colorOnly);
        assertEquals(2, layout.spanCount());
        assertEquals("ab", layout.text().substring(layout.spanStart(0), layout.spanEnd(0)));
    }

    @Test
    void spanStyleNeedsTheLayoutsSchema() {
        TextLayout layout = layout(Node.text("a"));
        var other = new RunStyle(new RunStyleSchema(List.of(Style.COLOR)));
        assertThrows(IllegalArgumentException.class, () -> layout.spanStyle(0, other));
    }

    @Test
    void spanAtFindsTheSpanOfEachChar() {
        TextLayout layout = layout(Node.text("ab§cde§rf"));
        int[] expected = {0, 0, 1, 1, 2};
        for (int offset = 0; offset < expected.length; offset++) {
            assertEquals(expected[offset], layout.spanAt(offset), "offset " + offset);
        }
    }
}
