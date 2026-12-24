package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.dom.BoolProperty;
import dev.adventurecraft.awakening.dom.IntProperty;
import dev.adventurecraft.awakening.dom.ObjectProperty;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleProperty;
import it.unimi.dsi.fastutil.ints.IntArrayList;

import java.util.Arrays;
import java.util.List;

/**
 * The style properties a {@link TextLayout} keeps for each span, and how they are encoded: a header
 * int with one bit per property, in list order, then one int for each set bit whose property
 * carries a value, in bit order.
 * <ul>
 * <li>A bool that cannot be null: the bit is the value.
 * <li>A bool that can be null: the bit says it is not null; the int is 0 or 1.
 * <li>An int that can be null: the bit says it is not null; the int is the value.
 * <li>An int that cannot be null: the bit says it differs from its initial value; the int is the
 * value.
 * </ul>
 * Each style has one encoding, so two styles are equal when their ints are. Object properties are
 * not supported: they would need a table beside the ints.
 */
public final class RunStyleSchema {

    public static final int MAX_PROPERTIES = Integer.SIZE;

    private final StyleProperty<?>[] properties;
    /** The bit of each property, by {@link StyleProperty#id()}; -1 for one not kept. */
    private final int[] bitById;
    /** The bits that are followed by an int when set. */
    private final int valueBits;

    public RunStyleSchema(List<? extends StyleProperty<?>> properties) {
        if (properties.size() > MAX_PROPERTIES) {
            throw new IllegalArgumentException(
                "A run style keeps at most " + MAX_PROPERTIES + " properties, not " + properties.size() + ".");
        }
        this.properties = properties.toArray(StyleProperty<?>[]::new);

        int maxId = -1;
        for (StyleProperty<?> property : this.properties) {
            maxId = Math.max(maxId, property.id());
        }
        this.bitById = new int[maxId + 1];
        Arrays.fill(this.bitById, -1);

        int valueBits = 0;
        for (int bit = 0; bit < this.properties.length; bit++) {
            StyleProperty<?> property = this.properties[bit];
            if (property instanceof ObjectProperty<?>) {
                throw new IllegalArgumentException("Object style property " + property + " cannot be kept in a run style.");
            }
            if (this.bitById[property.id()] != -1) {
                throw new IllegalArgumentException("Style property " + property + " is listed twice.");
            }
            this.bitById[property.id()] = bit;
            if (!(property instanceof BoolProperty) || property.canBeNull()) {
                valueBits |= 1 << bit;
            }
        }
        this.valueBits = valueBits;
    }

    public int size() {
        return this.properties.length;
    }

    public StyleProperty<?> property(int bit) {
        return this.properties[bit];
    }

    /** The property's bit, or -1 if it is not kept. */
    public int bitOf(StyleProperty<?> property) {
        int id = property.id();
        return id < this.bitById.length ? this.bitById[id] : -1;
    }

    /** The bits that are followed by an int when set. */
    public int valueBits() {
        return this.valueBits;
    }

    /** Appends the encoding of the kept properties' values in the style. */
    public void encode(Style style, IntArrayList out) {
        int header = out.size();
        // reserve slot for the header
        out.add(0);
        int bits = 0;
        for (int i = 0; i < this.properties.length; i++) {
            int bit = 1 << i;
            switch (this.properties[i]) {
                case BoolProperty p when !p.canBeNull() -> {
                    if (style.get(p)) {
                        bits |= bit;
                    }
                }
                case BoolProperty p -> {
                    if (!style.isNull(p)) {
                        bits |= bit;
                        out.add(style.get(p) ? 1 : 0);
                    }
                }
                case IntProperty p when p.canBeNull() -> {
                    if (!style.isNull(p)) {
                        bits |= bit;
                        out.add(style.get(p));
                    }
                }
                case IntProperty p -> {
                    int value = style.get(p);
                    if (value != p.initial()) {
                        bits |= bit;
                        out.add(value);
                    }
                }
                case ObjectProperty<?> p -> throw new IllegalStateException("The constructor rejects object properties.");
            }
        }
        out.set(header, bits);
    }

    public @Override String toString() {
        return "run-style-schema" + Arrays.toString(this.properties);
    }
}
