package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Node.Walk;

/**
 * Turns {@code §} codes in text into styles, so that subclasses don't have to read them.
 * <p>
 * A code holds until {@code §r} or the end of its run (see {@link ChatFormat#getByLegacyCode}).
 * <p>
 * The codes are cut from the text, unless the subclass keeps them. A lone {@code §} at the end of a
 * run is cut as well, as in vanilla, so that it can't form a code with the next run.
 */
public abstract class LegacyFormatter extends Formatter {

    private final boolean keepCodes;

    /** @param keepCodes leaves each code in the text, at the start of the piece that it styles. */
    protected LegacyFormatter(boolean keepCodes) {
        this.keepCodes = keepCodes;
    }

    /**
     * Receives each piece of text between codes, in the current {@link #style()}. It is never empty.
     * The text may be a buffer that is reused: copy the piece rather than keep it.
     *
     * @return {@link Walk#STOP} to end the walk.
     */
    protected abstract Walk accept(CharSequence text, int start, int end);

    protected final @Override Walk accept(CharSequence run) {
        int length = run.length();
        int start = 0;
        int pushed = 0;
        Walk walk = Walk.CONTINUE;
        for (int i = 0; i < length && walk != Walk.STOP; i++) {
            if (run.charAt(i) != ChatFormat.CODE_PREFIX) {
                continue;
            }
            if (start < i) {
                walk = this.accept(run, start, i);
            }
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
        if (start < length && walk != Walk.STOP) {
            walk = this.accept(run, start, length);
        }
        this.pop(pushed);
        return walk;
    }
}
