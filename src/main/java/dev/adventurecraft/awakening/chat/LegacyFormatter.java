package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Node.Walk;
import dev.adventurecraft.awakening.text.LayoutFormatter;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;

/**
 * Lays out text and turns the {@code §} codes in it into styles as it is appended.
 * <p>
 * A code holds until {@code §r} or the end of its run (see {@link ChatFormat#getByLegacyCode}).
 */
public final class LegacyFormatter extends LayoutFormatter {

    private final boolean keepCodes;

    /**
     * @param keepCodes whether to keep each code, at the start of the piece that it styles. Otherwise they are left out
     *                  of the text. A lone {@code §} at the end of a run is then cut as well, as in vanilla, so that it
     *                  can't form a code with the next run.
     */
    public LegacyFormatter(StyleSchema schema, boolean keepCodes) {
        super(schema);
        this.keepCodes = keepCodes;
    }

    /** @param keepCodes see {@link #LegacyFormatter} */
    public static TextLayout layout(Node node, StyleSchema schema, boolean keepCodes) {
        var formatter = new LegacyFormatter(schema, keepCodes);
        node.display(formatter);
        return formatter.build();
    }

    /** Cuts the run at its codes, and appends each piece while its style is pushed. */
    protected @Override Walk accept(CharSequence run) {
        int length = run.length();
        int start = 0;
        int pushed = 0;
        for (int i = 0; i < length; i++) {
            if (run.charAt(i) != ChatFormat.CODE_PREFIX) {
                continue;
            }
            this.append(run, start, i);
            start = i;
            if (ChatFormat.isLegacyCode(run, i, length)) {
                i++;
                ChatFormat format = ChatFormat.getByLegacyCode(run.charAt(i));
                if (format == ChatFormat.RESET) {
                    this.pop(pushed);
                    pushed = 0;
                }
                else {
                    pushed += format.push(this);
                }
            }
            if (!this.keepCodes) {
                start = i + 1;
            }
        }
        this.append(run, start, length);
        this.pop(pushed);
        return Walk.CONTINUE;
    }
}
