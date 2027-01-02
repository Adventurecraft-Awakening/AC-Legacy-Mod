package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.common.TextRect;
import dev.adventurecraft.awakening.dom.ArrayListNode;
import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleRule;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LineBreakerTest {

    static final StyleSchema SCHEMA = new StyleSchema(List.of(Style.COLOR));

    /** 'W' is 10 wide, a newline 0, other chars 1 to 3. */
    static int widthOf(char c) {
        if (c == 'W') {
            return 10;
        }
        if (c == '\n') {
            return 0;
        }
        return 1 + c % 3;
    }

    /** Measures like {@code MixinTextRenderer2.measureText}, for text without {@code §} codes. */
    static final TextMeasurer MEASURER = (text, start, end, maxWidth, newLines) -> {
        int width = 0;
        int i;
        for (i = start; i < end; ++i) {
            char c = text.charAt(i);
            width += widthOf(c);
            if (width > maxWidth) {
                break;
            }
            else if (newLines && c == '\n') {
                i++;
                break;
            }
        }
        return new TextRect(i - start, width);
    };

    static List<String> lines(TextLayout layout, int maxWidth) {
        var lines = new ArrayList<String>();
        for (TextLine line : LineBreaker.split(layout, MEASURER, maxWidth)) {
            lines.add(layout.text().substring(line.start(), line.end()));
        }
        return lines;
    }

    @Test
    void breaksAfterCommasIfAsked() {
        var layout = TextLayout.of(Node.text("(aa b, cc d, ee f): g"), SCHEMA);
        int width = MEASURER.measureText("(aa b, cc", 0, 9).width();
        var lines = LineBreaker.split(layout, MEASURER, width, true).stream()
            .map(line -> layout.text().substring(line.start(), line.end()))
            .toList();
        assertEquals(List.of("(aa b,", "cc d,", "ee f): g"), lines);
        assertEquals("(aa b, cc", lines(layout, width).getFirst());
    }

    @Test
    void breaksPathsAfterSlashes() {
        var layout = TextLayout.of(Node.text("Dir: /aa/bbbb/cc dd/ee"), SCHEMA);
        int width = MEASURER.measureText("Dir: /aa/b", 0, 10).width();
        var lines = LineBreaker.splitPath(layout, MEASURER, width).stream()
            .map(line -> layout.text().substring(line.start(), line.end()))
            .toList();
        assertEquals(List.of("Dir: /aa/", "bbbb/cc", "dd/ee"), lines);
    }

    static List<String> lines(String text, int maxWidth) {
        return lines(TextLayout.of(Node.text(text), SCHEMA), maxWidth);
    }

    @Test
    void breaksLongWordsAtAnyChar() {
        // a=2, b=3, c=1: "abca" is 8 wide.
        assertEquals(List.of("abca", "bc"), lines("abcabc", 8));
        assertEquals(List.of("a", "abca", "bc"), lines("a abcabc", 8));
    }

    @Test
    void breaksAtSpaces() {
        // A space is 3 wide.
        assertEquals(List.of("ab", "abc"), lines("ab abc", 10));
        assertEquals(List.of("ab abc"), lines("ab abc", 14));
        assertEquals(List.of("ab", "ca"), lines("ab ca", 5)); // The space is what doesn't fit.
        assertEquals(List.of("ab"), lines("ab ", 5));
        assertEquals(List.of("a ", "b"), lines("a  b", 9));
        assertEquals(List.of("  a", "bc"), lines("  abc", 8)); // Not a line of only spaces.
        assertEquals(List.of("ab", "cab"), lines("ab  cab", 6));
        assertEquals(List.of("ab", "cd"), lines("ab \ncd", 5));
        assertEquals(List.of("ab", "", "cd"), lines("ab \n\ncd", 5));
        assertEquals(List.of("ab"), lines("ab \n", 5));
    }

    @Test
    void breaksAtSpacesOfEarlierSpans() {
        Node node = ListNode.of(
            Node.text("ab a", StyleRule.of(Style.COLOR, 1)), Node.text("b", StyleRule.of(Style.COLOR, 2)),
            Node.text("c ab", StyleRule.of(Style.COLOR, 3)));
        List<TextLine> lines = LineBreaker.split(TextLayout.of(node, SCHEMA), MEASURER, 10);
        assertEquals(List.of(new TextLine(0, 2, 5), new TextLine(3, 6, 6), new TextLine(7, 9, 5)), lines);
    }

    @Test
    void breaksAfterNewlines() {
        assertEquals(List.of("ab", "", "cd"), lines("ab\n\ncd", 100));
    }

    @Test
    void trailingNewlineAddsNoLine() {
        assertEquals(List.of("ab"), lines("ab\n", 100));
    }

    @Test
    void emptyTextHasNoLines() {
        assertEquals(List.of(), lines("", 100));
    }

    @Test
    void charWiderThanTheLineGetsItsOwnLine() {
        assertEquals(List.of("a", "W", "a"), lines("aWa", 4));
    }

    @Test
    void lineWidthLeavesOutTheCharThatDidNotFit() {
        List<TextLine> lines = LineBreaker.split(TextLayout.of(Node.text("aaW"), SCHEMA), MEASURER, 4);
        assertEquals(List.of(new TextLine(0, 2, 4), new TextLine(2, 3, 10)), lines);
    }

    /** The loop {@code AC_ChatMessage.rebuild} used before spans, over one string. */
    static List<String> oldLines(String text, int maxWidth) {
        var lines = new ArrayList<String>();
        int offset = 0;
        while (true) {
            TextRect rect = MEASURER.measureText(text, offset, text.length(), maxWidth, true);
            if (rect.charCount() == 0) {
                break;
            }
            int lineEnd = offset + rect.charCount();
            int last = lineEnd - 1;
            if (last > 0 && last < text.length() && text.charAt(last) == '\n') {
                lineEnd -= 1;
            }
            lines.add(text.substring(offset, lineEnd));
            offset += rect.charCount();
        }
        return lines;
    }

    @Test
    void spansBreakWhereOneStringDidBefore() {
        var random = new Random(1);
        String alphabet = "abcd\n"; // It didn't break at spaces.
        for (int round = 0; round < 2000; round++) {
            var text = new StringBuilder();
            var node = new ArrayListNode();
            int pieces = 1 + random.nextInt(6);
            for (int p = 0; p < pieces; p++) {
                var piece = new StringBuilder();
                int length = 1 + random.nextInt(8);
                for (int i = 0; i < length; i++) {
                    piece.append(alphabet.charAt(random.nextInt(alphabet.length())));
                }
                text.append(piece);
                // A color per piece, so each piece is its own span.
                node.add(Node.text(piece.toString(), StyleRule.of(Style.COLOR, p)));
            }
            // The old loop kept a newline at offset 0 in its line; skip that case.
            if (text.charAt(0) == '\n') {
                continue;
            }
            // At least the widest char: the old loop dropped the rest of a message at one that did not fit.
            int maxWidth = 3 + random.nextInt(10);
            TextLayout layout = TextLayout.of(node, SCHEMA);
            assertEquals(pieces, layout.spanCount());
            assertEquals(oldLines(text.toString(), maxWidth), lines(layout, maxWidth), "\"" + text + "\" at " + maxWidth);
        }
    }
}
