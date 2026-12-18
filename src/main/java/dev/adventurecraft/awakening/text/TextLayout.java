package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.dom.Node;

import java.util.Arrays;

/**
 * A node's rendered text as one string, cut into spans that each have one {@link RunStyle}: the
 * values of the properties its {@link RunStyleSchema} keeps.
 * Span {@code i} covers {@code [spanStart(i), spanEnd(i))}; spans are in order, cover the whole
 * text and are never empty. The text holds no {@code §} codes: the layout turned them into spans.
 */
public final class TextLayout {

    private final RunStyleSchema schema;

    private final String text;
    private final int[] spanStarts;

    /** Where each span's style starts in {@link #styles}. */
    private final int[] styleOffsets;
    /** Each span's {@link RunStyle} encoding. */
    private final int[] styles;

    TextLayout(RunStyleSchema schema, String text, int[] spanStarts, int[] styleOffsets, int[] styles) {
        this.schema = schema;
        this.text = text;
        this.spanStarts = spanStarts;
        this.styleOffsets = styleOffsets;
        this.styles = styles;
    }

    /** Lays out the node, keeping the schema's properties: a change in another one starts no span. */
    public static TextLayout of(Node node, RunStyleSchema schema) {
        var formatter = new LayoutFormatter(schema);
        node.display(formatter);
        return formatter.build();
    }

    public RunStyleSchema schema() {
        return this.schema;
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

    /** Decodes the span's style into {@code into}, which must have this layout's schema, and returns it. */
    public RunStyle spanStyle(int span, RunStyle into) {
        if (into.schema() != this.schema) {
            throw new IllegalArgumentException("The run style is for " + into.schema() + ", not " + this.schema + ".");
        }
        into.decode(this.styles, this.styleOffsets[span]);
        return into;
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
        var style = new RunStyle(this.schema);
        for (int i = 0; i < this.spanCount(); i++) {
            if (i > 0) {
                builder.append(", ");
            }
            builder
                .append(this.spanStyle(i, style))
                .append('{')
                .append(this.text, this.spanStart(i), this.spanEnd(i))
                .append('}');
        }
        return builder.append(']').toString();
    }
}
