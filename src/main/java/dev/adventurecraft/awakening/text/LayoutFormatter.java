package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.chat.LegacyFormatter;
import dev.adventurecraft.awakening.dom.Node.Walk;
import it.unimi.dsi.fastutil.ints.IntArrayList;

import java.util.Arrays;

/**
 * Builds a {@link TextLayout}: appends each run of text and starts a span where a property the
 * schema keeps changes.
 */
final class LayoutFormatter extends LegacyFormatter {

    private final RunStyleSchema schema;

    private final StringBuilder text = new StringBuilder();
    private final IntArrayList spanStarts = new IntArrayList();

    /** Where each span's style starts in {@link #styles}. */
    private final IntArrayList styleOffsets = new IntArrayList();
    /** Each span's {@link RunStyle} encoding, in span order. */
    private final IntArrayList styles = new IntArrayList();

    LayoutFormatter(RunStyleSchema schema) {
        super(false);
        this.schema = schema;
    }

    protected @Override Walk accept(CharSequence text, int start, int end) {
        int offset = this.styles.size();
        this.schema.encode(this.style(), this.styles);

        int last = this.styleOffsets.size() - 1;
        int[] data = this.styles.elements();
        if (last >= 0 && Arrays.equals(data, this.styleOffsets.getInt(last), offset, data, offset, this.styles.size())) {
            // The style of the last span: drop the copy and extend that span.
            this.styles.size(offset);
        }
        else {
            this.spanStarts.add(this.text.length());
            this.styleOffsets.add(offset);
        }
        this.text.append(text, start, end);
        return Walk.CONTINUE;
    }

    TextLayout build() {
        return new TextLayout(
            this.schema,
            this.text.toString(),
            this.spanStarts.toIntArray(),
            this.styleOffsets.toIntArray(),
            this.styles.toIntArray()
        );
    }
}
