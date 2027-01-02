package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.common.TextRect;

import java.util.ArrayList;
import java.util.List;

/** Cuts a {@link TextLayout} into lines that fit a width. */
public final class LineBreaker {

    private LineBreaker() {
    }

    /**
     * Breaks after a newline, and where a line would get wider than {@code maxWidth}: at the last
     * space, which is left out of both lines, or inside of a word that is too long for a line. A line
     * holds at least one char, so a char wider than {@code maxWidth} gets a line of its own.
     */
    public static List<TextLine> split(TextLayout layout, TextMeasurer measurer, int maxWidth) {
        return split(layout, measurer, maxWidth, false);
    }

    /** @param preferCommas whether to break at the last space after a comma instead, if the line has one */
    public static List<TextLine> split(
        TextLayout layout,
        TextMeasurer measurer,
        int maxWidth,
        boolean preferCommas
    ) {
        return split(layout, measurer, maxWidth, preferCommas, false);
    }

    /** Breaks after slashes too, as a path without spaces would be one long word. */
    public static List<TextLine> splitPath(TextLayout layout, TextMeasurer measurer, int maxWidth) {
        return split(layout, measurer, maxWidth, false, true);
    }

    private static List<TextLine> split(
        TextLayout layout,
        TextMeasurer measurer,
        int maxWidth,
        boolean preferCommas,
        boolean breakAfterSlashes
    ) {
        String text = layout.text();
        int length = text.length();
        var lines = new ArrayList<TextLine>();
        int pos = 0;
        int span = 0;
        while (pos < length) {
            int lineStart = pos;
            int width = 0;
            while (layout.spanEnd(span) <= pos) {
                span++;
            }
            int firstSpan = span;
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
            else if (pos < length) {
                int space = preferCommas ? findLastSpace(text, lineStart, pos, true) : -1;
                if (space < 0) {
                    space = findLastSpace(text, lineStart, pos, false);
                }
                int slash = breakAfterSlashes ? findLastSlash(text, lineStart, pos) : -1;
                if (slash > space) {
                    lineEnd = slash + 1;
                    pos = lineEnd;
                    span = firstSpan;
                    width = measure(layout, measurer, firstSpan, lineStart, lineEnd);
                }
                else if (space >= 0) {
                    lineEnd = space;
                    pos = space + 1;
                    // The rest of the gap would indent the next line, or be a line of its own before a newline.
                    while (pos < length && text.charAt(pos) == ' ') {
                        pos++;
                    }
                    if (pos < length && text.charAt(pos) == '\n') {
                        pos++;
                    }
                    span = firstSpan;
                    width = measure(layout, measurer, firstSpan, lineStart, lineEnd);
                }
            }
            lines.add(new TextLine(lineStart, lineEnd, width));
        }
        return lines;
    }

    /** Finds the last space up to and including the end, or -1 if there is no word before one. */
    private static int findLastSpace(String text, int start, int end, boolean afterComma) {
        int space = end;
        while (space > start && (text.charAt(space) != ' ' || afterComma && text.charAt(space - 1) != ',')) {
            space--; // Not lastIndexOf, which goes on to the start of the text.
        }
        return space > start && !text.substring(start, space).isBlank() ? space : -1;
    }

    /** Finds the last slash or backslash before the end, or -1. */
    private static int findLastSlash(String text, int start, int end) {
        int slash = end - 1;
        while (slash >= start && text.charAt(slash) != '/' && text.charAt(slash) != '\\') {
            slash--;
        }
        return slash >= start ? slash : -1;
    }

    private static int measure(TextLayout layout, TextMeasurer measurer, int span, int start, int end) {
        int width = 0;
        for (int pos = start; pos < end; span++) {
            int partEnd = Math.min(layout.spanEnd(span), end);
            width += measurer.measureText(layout.text(), pos, partEnd).width();
            pos = partEnd;
        }
        return width;
    }
}
