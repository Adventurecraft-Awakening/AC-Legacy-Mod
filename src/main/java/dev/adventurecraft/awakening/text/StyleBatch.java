package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.dom.BoolProperty;
import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.IntProperty;
import dev.adventurecraft.awakening.dom.ObjectProperty;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleProperty;
import dev.adventurecraft.awakening.dom.StyleSlots;
import org.jetbrains.annotations.Nullable;

import java.util.StringJoiner;

/**
 * The styles of runs of text, one per row, like a RecordBatch of Arrow: a column for each property of the
 * {@link StyleSchema}. Reading a property that has none throws.
 * <p>
 * Only its {@link LayoutFormatter} adds rows; the batch of a {@link TextLayout} never changes.
 */
public final class StyleBatch {

    private final StyleSchema schema;
    /** The values of each property, by row. */
    private final StyleSlots[] columns;
    private int size;

    StyleBatch(StyleSchema schema) {
        this.schema = schema;
        this.columns = new StyleSlots[schema.size()];
        for (int i = 0; i < this.columns.length; i++) {
            this.columns[i] = new StyleSlots();
        }
    }

    private StyleBatch(StyleBatch batch) {
        this.schema = batch.schema;
        this.columns = new StyleSlots[batch.columns.length];
        for (int i = 0; i < this.columns.length; i++) {
            this.columns[i] = batch.columns[i].copy(batch.size);
        }
        this.size = batch.size;
    }

    StyleSchema schema() {
        return this.schema;
    }

    /** The number of rows. */
    public int size() {
        return this.size;
    }

    /** Adds a row with the kept properties of the style. */
    void add(Style style) {
        for (int i = 0; i < this.columns.length; i++) {
            this.columns[i].set(this.size, this.schema.property(i), style);
        }
        this.size++;
    }

    /** Whether the kept properties of the style are those of the last row. */
    boolean endsWith(Style style) {
        if (this.size == 0) {
            return false;
        }
        for (int i = 0; i < this.columns.length; i++) {
            if (!this.columns[i].matches(this.size - 1, this.schema.property(i), style)) {
                return false;
            }
        }
        return true;
    }

    /** A batch with the same rows and no room for more. */
    StyleBatch copy() {
        return new StyleBatch(this);
    }

    public boolean isNull(int row, StyleProperty<?> property) {
        return this.column(property).isNull(row, property);
    }

    /** @throws IllegalStateException if the value {@link #isNull}. */
    public boolean get(int row, BoolProperty property) {
        return this.column(property).get(row, property);
    }

    /** @throws IllegalStateException if the value {@link #isNull}. */
    public int get(int row, IntProperty property) {
        return this.column(property).get(row, property);
    }

    public <T> @Nullable T get(int row, ObjectProperty<T> property) {
        return this.column(property).get(row, property);
    }

    /**
     * Pushes the values of a row. Initial ones, such as null, are left out, so they are inherited.
     *
     * @return the count to pop.
     */
    public int push(int row, Formatter f) {
        int pushed = 0;
        for (int i = 0; i < this.columns.length; i++) {
            StyleProperty<?> property = this.schema.property(i);
            if (!this.columns[i].matches(row, property, Style.INITIAL)) {
                f.push(property, this.columns[i], row);
                pushed++;
            }
        }
        return pushed;
    }

    /** The values of a row that aren't null, as text. */
    public String describe(int row) {
        var text = new StringJoiner(", ", "style{", "}");
        for (int i = 0; i < this.columns.length; i++) {
            if (!this.columns[i].isNull(row, this.schema.property(i))) {
                text.add(this.columns[i].describe(row, this.schema.property(i)));
            }
        }
        return text.toString();
    }

    private StyleSlots column(StyleProperty<?> property) {
        int column = this.schema.columnOf(property);
        if (column < 0) {
            throw new IllegalArgumentException("Style property " + property + " is not kept by " + this.schema + ".");
        }
        return this.columns[column];
    }
}
