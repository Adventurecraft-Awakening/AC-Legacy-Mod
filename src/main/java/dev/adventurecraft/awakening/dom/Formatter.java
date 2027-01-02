package dev.adventurecraft.awakening.dom;

import dev.adventurecraft.awakening.dom.Node.Walk;
import org.jetbrains.annotations.Nullable;

/**
 * Where nodes write their text while tracking style.
 * Subclasses decide what to do with each run of text.
 * <p>
 * Not thread-safe: use one per walk.
 *
 * @see Node#display(Formatter)
 */
public abstract class Formatter {

    private final StyleStack styles = new StyleStack();

    private final StringBuilder run = new StringBuilder();
    private boolean inRun;

    protected Formatter() {
    }

    /** Starts the walk with the rule's values, which everything written inherits. */
    protected Formatter(StyleRule initial) {
        this.styles.push(initial);
    }

    /** The style in effect at this point of the walk. Its values change as the walk goes on. */
    public Style style() {
        return this.styles;
    }

    /**
     * Receives each run of text: the part from {@code start} to {@code end}. Read the properties it needs from
     * {@link #style()} during the call. The text may be a buffer that is reused for the next run: copy it rather
     * than keep it.
     *
     * @return {@link Walk#STOP} to end the walk.
     */
    protected abstract Walk accept(CharSequence text, int start, int end);

    /** Writes text in the current style. */
    public final Walk write(CharSequence text) {
        return this.write(text, 0, text.length());
    }

    /** Writes a part of the text in the current style, without copying it. */
    public final Walk write(CharSequence text, int start, int end) {
        return this.accept(text, start, end);
    }

    /** Writes text with the values set over the current style. */
    public final Walk write(CharSequence text, StyleRule rule) {
        return this.write(text, 0, text.length(), rule);
    }

    /** Writes a part of the text with the values set over the current style, without copying it. */
    public final Walk write(CharSequence text, int start, int end, StyleRule rule) {
        int pushed = this.styles.push(rule);
        Walk walk = this.accept(text, start, end);
        this.styles.pop(pushed);
        return walk;
    }

    /**
     * Starts a run of text: append to the returned builder, then call {@link #endRun}. The builder
     * is valid until then; do not display other nodes in between.
     */
    public final StringBuilder beginRun() {
        if (this.inRun) {
            throw new IllegalStateException("A run is already open.");
        }
        this.inRun = true;
        this.run.setLength(0);
        return this.run;
    }

    /** Ends the run from {@link #beginRun} and writes it in the current style. */
    public final Walk endRun() {
        this.closeRun();
        return this.write(this.run);
    }

    /** Ends the run from {@link #beginRun} and writes it with the values set over the current style. */
    public final Walk endRun(StyleRule rule) {
        this.closeRun();
        return this.write(this.run, rule);
    }

    private void closeRun() {
        if (!this.inRun) {
            throw new IllegalStateException("No run is open.");
        }
        this.inRun = false;
    }

    /**
     * Sets one property for what is written until the matching {@link #pop}, without allocating:
     * for a value computed during the walk, such as a color parsed from the text it colors.
     */
    public final void push(BoolProperty property, boolean value) {
        this.styles.push(property, value);
    }

    public final void push(BoolProperty property, @Nullable Boolean value) {
        this.styles.push(property, value);
    }

    /** See {@link #push(BoolProperty, boolean)}. */
    public final void push(IntProperty property, int value) {
        this.styles.push(property, value);
    }

    public final void push(IntProperty property, @Nullable Integer value) {
        this.styles.push(property, value);
    }

    /** See {@link #push(BoolProperty, boolean)}. */
    public final <T> void push(ObjectProperty<T> property, @Nullable T value) {
        this.styles.push(property, value);
    }

    /** Sets a property that {@link StyleProperty#canBeNull()} to null; see {@link #push(BoolProperty, boolean)}. */
    public final void pushNull(StyleProperty<?> property) {
        this.styles.pushNull(property);
    }

    /** Pushes the value that the property has in the slot. */
    public final void push(StyleProperty<?> property, StyleSlots from, int slot) {
        this.styles.push(property, from, slot);
    }

    /** Undoes the last {@code count} values pushed with {@link #push} or {@link #pushNull}. */
    public final void pop(int count) {
        this.styles.pop(count);
    }

    /** Displays a node with a rule applied over the current style. */
    public final Walk display(Node node, StyleRule rule) {
        int pushed = this.styles.push(rule);
        int depth = this.styles.depth();
        Walk walk = node.display(this);
        if (this.styles.depth() != depth) {
            throw new IllegalStateException(
                "Displaying " + node + " left " + (this.styles.depth() - depth) + " style values pushed.");
        }
        this.styles.pop(pushed);
        return walk;
    }
}
