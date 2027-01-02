package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Node.Walk;
import it.unimi.dsi.fastutil.ints.IntArrayList;

/**
 * Builds a {@link TextLayout}, from nodes or from text written to it: appends each run of text and starts a span where a
 * property the schema keeps changes.
 */
public class LayoutFormatter extends Formatter {

    private final StringBuilder text = new StringBuilder();
    private final IntArrayList spanStarts = new IntArrayList();
    /** The style of each span. */
    private final StyleBatch styles;

    public LayoutFormatter(StyleSchema schema) {
        this.styles = new StyleBatch(schema);
    }

    /** The length of the text so far. */
    public int length() {
        return this.text.length();
    }

    protected @Override Walk accept(CharSequence text, int start, int end) {
        this.append(text, start, end);
        return Walk.CONTINUE;
    }

    /** Appends a part of a run in the current style. */
    protected final void append(CharSequence text, int start, int end) {
        if (start == end) {
            return; // A span is never empty.
        }
        // Otherwise the text extends the last span.
        if (!this.styles.endsWith(this.style())) {
            this.spanStarts.add(this.text.length());
            this.styles.add(this.style());
        }
        this.text.append(text, start, end);
    }

    public TextLayout build() {
        return new TextLayout(this.text.toString(), this.spanStarts.toIntArray(), this.styles.copy());
    }
}
