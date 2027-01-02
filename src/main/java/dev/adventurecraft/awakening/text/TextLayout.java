package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Node;

import java.util.Arrays;

/**
 * A node's rendered text as one string, cut into spans that each have one style: the
 * values of the properties its {@link StyleSchema} keeps.
 * Span {@code i} covers {@code [spanStart(i), spanEnd(i))}; spans are in order, cover the whole
 * text and are never empty.
 * <p>
 * It is a node itself, which shows the text as it was when it was laid out.
 */
public final class TextLayout implements Node {

    private final String text;
    private final int[] spanStarts;
    /** The style of each span, by row. */
    private final StyleBatch styles;

    TextLayout(String text, int[] spanStarts, StyleBatch styles) {
        this.text = text;
        this.spanStarts = spanStarts;
        this.styles = styles;
    }

    /** Lays out the node, keeping the schema's properties: a change in another one starts no span. */
    public static TextLayout of(Node node, StyleSchema schema) {
        var formatter = new LayoutFormatter(schema);
        node.display(formatter);
        return formatter.build();
    }

    /** The same spans, with one char of the text replaced by another. */
    public TextLayout replace(char from, char to) {
        return new TextLayout(this.text.replace(from, to), this.spanStarts, this.styles);
    }

    /** The same spans, of only a part of the text. */
    public TextLayout part(int start, int end) {
        var out = new LayoutFormatter(this.styles.schema());
        for (int i = 0; i < this.spanCount(); i++) {
            int from = Math.max(this.spanStart(i), start);
            int to = Math.min(this.spanEnd(i), end);
            if (from < to) {
                int pushed = this.styles.push(i, out);
                out.append(this.text, from, to);
                out.pop(pushed);
            }
        }
        return out.build();
    }

    public @Override Walk display(Formatter f) {
        for (int i = 0; i < this.spanCount(); i++) {
            int pushed = this.styles.push(i, f);
            f.beginRun().append(this.text, this.spanStart(i), this.spanEnd(i));
            Walk walk = f.endRun();
            f.pop(pushed);
            if (walk == Walk.STOP) {
                return Walk.STOP;
            }
        }
        return Walk.CONTINUE;
    }

    /** The style of each span, by row. */
    public StyleBatch styles() {
        return this.styles;
    }

    public String text() {
        return this.text;
    }

    public int spanCount() {
        return this.spanStarts.length;
    }

    public int spanStart(int span) {
        return this.spanStarts[span];
    }

    public int spanEnd(int span) {
        int next = span + 1;
        return next < this.spanStarts.length ? this.spanStarts[next] : this.text.length();
    }

    /** The span that holds the char at {@code offset}. */
    public int spanAt(int offset) {
        if (offset < 0 || offset >= this.text.length()) {
            throw new IndexOutOfBoundsException("Offset " + offset + " outside text of length " + this.text.length());
        }
        int i = Arrays.binarySearch(this.spanStarts, offset);
        // Not a start: the insertion point is the next span, so the char is in the one before.
        return i >= 0 ? i : -i - 2;
    }

    public @Override String toString() {
        var builder = new StringBuilder("layout[");
        for (int i = 0; i < this.spanCount(); i++) {
            if (i > 0) {
                builder.append(", ");
            }
            builder
                .append(this.styles.describe(i))
                .append('{')
                .append(this.text, this.spanStart(i), this.spanEnd(i))
                .append('}');
        }
        return builder.append(']').toString();
    }
}
