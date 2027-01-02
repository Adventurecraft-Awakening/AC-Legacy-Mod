package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.chat.ChatFormat;
import dev.adventurecraft.awakening.chat.LegacyFormatter;
import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleRule;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextLayoutTest {

    static final StyleSchema SCHEMA =
        new StyleSchema(List.of(Style.COLOR, Style.SHADOW_COLOR, Style.BOLD, Style.ITALIC));

    static final StyleRule PLAIN = StyleRule.EMPTY;
    static final StyleRule RED_STYLE = ChatFormat.RED.toStyle();
    static final StyleRule GREEN_STYLE = ChatFormat.GREEN.toStyle();

    static TextLayout layout(Node node) {
        return TextLayout.of(node, SCHEMA);
    }

    static TextLayout legacy(Node node) {
        return LegacyFormatter.layout(node, SCHEMA, false);
    }

    /** Each span as its text and style. */
    static List<String> spans(TextLayout layout) {
        var spans = new ArrayList<String>();
        for (int i = 0; i < layout.spanCount(); i++) {
            String text = layout.text().substring(layout.spanStart(i), layout.spanEnd(i));
            spans.add(text + " " + layout.styles().describe(i));
        }
        return spans;
    }

    /** A span as {@link #spans} gives it. */
    static String span(String text, StyleRule rule) {
        var batch = new StyleBatch(SCHEMA);
        batch.add(rule.resolve());
        return text + " " + batch.describe(0);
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
        assertEquals(color, layout.styles().get(0, Style.COLOR));
    }

    @Test
    void codesBecomeSpansAndLeaveTheText() {
        TextLayout layout = legacy(Node.text("a§cb§rc"));
        assertEquals("abc", layout.text());
        assertEquals(List.of(span("a", PLAIN), span("b", RED_STYLE), span("c", PLAIN)), spans(layout));
    }

    @Test
    void codesEndWithTheirRun() {
        Node node = ListNode.of(Node.text("§ca"), Node.text("b"));
        assertEquals(List.of(span("a", RED_STYLE), span("b", PLAIN)), spans(legacy(node)));
    }

    @Test
    void resetReturnsToTheRunsStyle() {
        Node node = Node.text("a§ab§rc", ChatFormat.RED.toStyle());
        assertEquals(
            List.of(span("a", RED_STYLE), span("b", GREEN_STYLE), span("c", RED_STYLE)),
            spans(legacy(node))
        );
    }

    @Test
    void colorCodeKeepsTheRunsFormats() {
        TextLayout layout = legacy(Node.text("§ca", StyleRule.of(Style.BOLD, true)));
        assertEquals(List.of(span("a", RED_STYLE.with(Style.BOLD, true))), spans(layout));
    }

    @Test
    void otherCodesAreWhite() {
        StyleRule white = ChatFormat.WHITE.toStyle();
        assertEquals(List.of(span("a", PLAIN), span("b", white)), spans(legacy(Node.text("a§zb"))));
        assertEquals(List.of(span("a", PLAIN), span("b", white)), spans(legacy(Node.text("a§lb"))));
    }

    @Test
    void loneSectionSignAtTheEndIsDropped() {
        // Kept, it would form "§c" with the next run.
        Node node = ListNode.of(Node.text("a§"), Node.text("cb"));
        assertEquals(List.of(span("acb", PLAIN)), spans(legacy(node)));
    }

    @Test
    void codesOutsideOfTheWrittenPartAreIgnored() {
        var out = new LegacyFormatter(SCHEMA, false);
        out.write("§ca§cb", 2, 4);
        assertEquals(List.of(span("a", PLAIN)), spans(out.build()));
    }

    @Test
    void codesHoldUntilTheNextOrReset() {
        Node node = Node.text("§cred §agreen§r plain");
        assertEquals(
            List.of(span("red ", RED_STYLE), span("green", GREEN_STYLE), span(" plain", PLAIN)),
            spans(legacy(node))
        );
    }

    @Test
    void keptCodesAreInTheSpanThatTheyStyle() {
        TextLayout layout = LegacyFormatter.layout(Node.text("a§cb§rc"), SCHEMA, true);
        assertEquals(List.of(span("a", PLAIN), span("§cb", RED_STYLE), span("§rc", PLAIN)), spans(layout));
    }

    @Test
    void codesArePlainTextToOtherLayouts() {
        assertEquals(List.of(span("a§cb§rc", PLAIN)), spans(layout(Node.text("a§cb§rc"))));
    }

    @Test
    void layoutIsANodeWithTheSameSpans() {
        StyleRule bold = StyleRule.of(Style.BOLD, true).with(Style.SHADOW_COLOR, 0);
        TextLayout layout = legacy(ListNode.of(Node.text("a§cb"), Node.text("c", bold), Node.text("d")));
        assertEquals(spans(layout), spans(layout(layout)));
    }

    @Test
    void layoutInheritsStyles() {
        StyleRule bold = StyleRule.of(Style.BOLD, true);
        TextLayout layout = legacy(Node.text("a§cb"));
        assertEquals(
            List.of(span("a", bold), span("b", RED_STYLE.with(Style.BOLD, true))),
            spans(layout(layout.withStyle(bold)))
        );
    }

    @Test
    void partKeepsItsStyles() {
        TextLayout layout = legacy(Node.text("ab§ccd§ref"));
        assertEquals(List.of(span("b", PLAIN), span("cd", RED_STYLE), span("e", PLAIN)), spans(layout.part(1, 5)));
        assertEquals(List.of(span("d", RED_STYLE)), spans(layout.part(3, 4)));
        assertEquals(0, layout.part(6, 6).spanCount());
    }

    @Test
    void onlyKeptPropertiesStartSpans() {
        var colorOnly = new StyleSchema(List.of(Style.COLOR));
        Node node = ListNode.of(Node.text("a", StyleRule.of(Style.BOLD, true)), Node.text("b"), Node.text("§cc"));
        TextLayout layout = LegacyFormatter.layout(node, colorOnly, false);
        assertEquals(2, layout.spanCount());
        assertEquals("ab", layout.text().substring(layout.spanStart(0), layout.spanEnd(0)));
    }

    @Test
    void spanAtFindsTheSpanOfEachChar() {
        TextLayout layout = legacy(Node.text("ab§cde§rf"));
        int[] expected = {0, 0, 1, 1, 2};
        for (int offset = 0; offset < expected.length; offset++) {
            assertEquals(expected[offset], layout.spanAt(offset), "offset " + offset);
        }
    }
}
