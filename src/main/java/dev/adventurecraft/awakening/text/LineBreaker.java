package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.common.TextRect;

import java.util.ArrayList;
import java.util.List;

/** Cuts a {@link TextLayout} into lines that fit a width. */
public final class LineBreaker {

    private LineBreaker() {
    }

    /**
     * Breaks after a newline, and before the char that would make a line wider than
     * {@code maxWidth}; that can be any char, not only a space. A line holds at least one char, so
     * a char wider than {@code maxWidth} gets a line of its own.
     */
    public static List<TextLine> split(TextLayout layout, TextMeasurer measurer, int maxWidth) {
        String text = layout.text();
        int length = text.length();
        var lines = new ArrayList<TextLine>();
        int pos = 0;
        int span = 0;
        while (pos < length) {
            int lineStart = pos;
            int width = 0;
            while (pos < length) {
                while (layout.spanEnd(span) <= pos) {
                    span++;
                }
                // Spans are measured one at a time, so that width can later depend on the span's style.
                int end = layout.spanEnd(span);
                TextRect rect = measurer.measureText(text, pos, end, maxWidth - width, true);
                int count = rect.charCount();
                if (count == 0 && pos == lineStart) {
                    count = 1;
                }
                else if (count == 0) {
                    break;
                }

                boolean newLine = text.charAt(pos + count - 1) == '\n';
                if (count < end - pos && !newLine) {
                    // The width of a cut measure includes the char that did not fit.
                    rect = measurer.measureText(text, pos, pos + count);
                }
                width += rect.width();
                pos += count;
                if (newLine || pos < end) {
                    break;
                }
            }

            int lineEnd = pos;
            if (text.charAt(lineEnd - 1) == '\n') {
                lineEnd--;
            }
            lines.add(new TextLine(lineStart, lineEnd, width));
        }
        return lines;
    }
}
