package dev.adventurecraft.awakening.dom;

import dev.adventurecraft.awakening.dom.Node.Walk;

/** Appends the text, without styles, until the builder reaches the limit. */
final class StringFormatter extends Formatter {

    private final StringBuilder builder;
    private final int limit;

    StringFormatter(StringBuilder builder, int limit) {
        this.builder = builder;
        this.limit = limit;
    }

    /** Starts the walk with the rule's values. */
    StringFormatter(StringBuilder builder, int limit, StyleRule initial) {
        super(initial);
        this.builder = builder;
        this.limit = limit;
    }

    protected @Override Walk accept(CharSequence text, int start, int end) {
        int rem = this.limit - this.builder.length();
        if (rem <= 0) {
            // The builder may have been longer than the limit before the walk.
            return Walk.STOP;
        }
        if (end - start > rem) {
            this.builder.append(text, start, start + rem);
            return Walk.STOP;
        }
        this.builder.append(text, start, end);
        return Walk.CONTINUE;
    }
}
