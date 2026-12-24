package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.dom.BoolProperty;
import dev.adventurecraft.awakening.dom.IntProperty;
import dev.adventurecraft.awakening.dom.ObjectProperty;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleProperty;
import org.jetbrains.annotations.Nullable;

/**
 * The style of one span of laid-out text, like vanilla's per-run {@code Style}: the values of the
 * properties its {@link RunStyleSchema} keeps, decoded from a {@link TextLayout}. Reuse one
 * across spans. Reading a property the schema does not keep throws.
 */
public final class RunStyle implements Style {

    private final RunStyleSchema schema;
    /** By bit; valid where the bit is set and carries a value. */
    private final int[] values;
    private int bits;

    public RunStyle(RunStyleSchema schema) {
        this.schema = schema;
        this.values = new int[schema.size()];
    }

    public RunStyleSchema schema() {
        return this.schema;
    }

    /**
     * Reads the encoding at {@code offset} into this.
     *
     * @return the offset after it.
     */
    public int decode(int[] data, int offset) {
        int bits = data[offset++];
        this.bits = bits;
        for (int rest = bits & this.schema.valueBits(); rest != 0; rest &= rest - 1) {
            this.values[Integer.numberOfTrailingZeros(rest)] = data[offset++];
        }
        return offset;
    }

    public @Override boolean isNull(StyleProperty<?> property) {
        return property.canBeNull() && !this.isSet(this.bitOf(property));
    }

    public @Override boolean get(BoolProperty property) {
        int bit = this.bitOf(property);
        if (!property.canBeNull()) {
            return this.isSet(bit);
        }
        if (!this.isSet(bit)) {
            throw nullError(property);
        }
        return this.values[bit] != 0;
    }

    public @Override int get(IntProperty property) {
        int bit = this.bitOf(property);
        if (this.isSet(bit)) {
            return this.values[bit];
        }
        if (property.canBeNull()) {
            throw nullError(property);
        }
        return property.initial();
    }

    /** Always throws: a run style keeps no object properties. */
    public @Override <T> @Nullable T get(ObjectProperty<T> property) {
        this.bitOf(property);
        throw new IllegalStateException("A run style keeps no object properties.");
    }

    private boolean isSet(int bit) {
        return (this.bits & (1 << bit)) != 0;
    }

    private int bitOf(StyleProperty<?> property) {
        int bit = this.schema.bitOf(property);
        if (bit < 0) {
            throw new IllegalArgumentException("Style property " + property + " is not kept by " + this.schema + ".");
        }
        return bit;
    }

    private static IllegalStateException nullError(StyleProperty<?> property) {
        return new IllegalStateException("Style property " + property + " is null; check isNull first.");
    }

    /** The properties whose bit is set, with their values. */
    public @Override String toString() {
        var builder = new StringBuilder("style{");
        String separator = "";
        for (int bit = 0; bit < this.schema.size(); bit++) {
            if (!this.isSet(bit)) {
                continue;
            }
            builder.append(separator).append(this.schema.property(bit));
            if ((this.schema.valueBits() & (1 << bit)) != 0) {
                builder.append('=').append(this.values[bit]);
            }
            separator = ", ";
        }
        return builder.append('}').toString();
    }
}
