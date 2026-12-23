package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.chat.ChatFormat;
import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Node.Walk;
import it.unimi.dsi.fastutil.ints.IntArrayList;

import java.util.Arrays;

/**
 * Builds a {@link TextLayout}: appends each run of text and starts a span where a property the
 * schema keeps changes.
 * A {@code §} code in a run holds until {@code §r} or the end of that run
 * (see {@link ChatFormat#getByLegacyCode}).
 */
final class LayoutFormatter extends Formatter {

    private final RunStyleSchema schema;

    private final StringBuilder text = new StringBuilder();
    private final IntArrayList spanStarts = new IntArrayList();

    /** Where each span's style starts in {@link #styles}. */
    private final IntArrayList styleOffsets = new IntArrayList();
    /** Each span's {@link RunStyle} encoding, in span order. */
    private final IntArrayList styles = new IntArrayList();

    LayoutFormatter(RunStyleSchema schema) {
        this.schema = schema;
    }

    protected @Override Walk accept(CharSequence run) {
        int length = run.length();
        int start = 0;
        int pushed = 0;
        for (int i = 0; i < length; i++) {
            if (run.charAt(i) != ChatFormat.CODE_PREFIX) {
                continue;
            }
            this.append(run, start, i);
            if (!ChatFormat.isLegacyCode(run, i, length)) {
                // A lone § at the end is dropped, as in vanilla, so it can't form a code with the next run.
                start = length;
                break;
            }
            var format = ChatFormat.getByLegacyCode(run.charAt(i + 1));
            if (format == ChatFormat.RESET) {
                this.pop(pushed);
                pushed = 0;
            }
            else {
                pushed += format.push(this);
            }
            i++;
            start = i + 1;
        }
        this.append(run, start, length);
        this.pop(pushed);
        return Walk.CONTINUE;
    }

    private void append(CharSequence run, int start, int end) {
        if (start == end) {
            return;
        }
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
        this.text.append(run, start, end);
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
