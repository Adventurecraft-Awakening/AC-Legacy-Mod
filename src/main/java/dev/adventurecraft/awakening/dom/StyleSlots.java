package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Objects;

/**
 * A list of style values, each stored unboxed in an array for its type, with bools packed into bits. An array is only
 * as long as the last value of its type needs. The caller knows which property each slot is for.
 * <p>
 * A slot without a value reads as null if its property {@link StyleProperty#canBeNull()}, or else as the initial value.
 */
public final class StyleSlots {

    private static final long[] NO_BITS = {};
    private static final int[] NO_INTS = {};
    private static final Object[] NO_OBJECTS = {};

    /** One bit per slot, set if it has a value. */
    private long[] present = NO_BITS;
    private long[] bools = NO_BITS;
    private int[] ints = NO_INTS;
    private @Nullable Object[] objects = NO_OBJECTS;

    /** A copy with room for {@code size} slots, which must include all that have a value. */
    public StyleSlots copy(int size) {
        var copy = new StyleSlots();
        int words = (size + Long.SIZE - 1) / Long.SIZE;
        // An array that no value needed yet stays the shared empty one.
        if (this.present.length != 0) {
            copy.present = Arrays.copyOf(this.present, words);
        }
        if (this.bools.length != 0) {
            copy.bools = Arrays.copyOf(this.bools, words);
        }
        if (this.ints.length != 0) {
            copy.ints = Arrays.copyOf(this.ints, size);
        }
        if (this.objects.length != 0) {
            copy.objects = Arrays.copyOf(this.objects, size);
        }
        return copy;
    }

    private static boolean getBit(long[] bits, int index) {
        int word = index / Long.SIZE;
        return word < bits.length && (bits[word] & 1L << index) != 0;
    }

    /** @return the array, or a longer one if it had no room for the bit */
    private static long[] setBit(long[] bits, int index, boolean value) {
        int word = index / Long.SIZE;
        if (word >= bits.length) {
            if (!value) {
                return bits;
            }
            bits = Arrays.copyOf(bits, Math.max(word + 1, bits.length * 2));
        }
        if (value) {
            bits[word] |= 1L << index;
        }
        else {
            bits[word] &= ~(1L << index);
        }
        return bits;
    }

    /** Whether a value was set, which may be the initial one. */
    boolean isPresent(int slot) {
        return getBit(this.present, slot);
    }

    public boolean isNull(int slot, StyleProperty<?> property) {
        return property.canBeNull() && !this.isPresent(slot);
    }

    /** @throws IllegalStateException if the value {@link #isNull}. */
    public boolean get(int slot, BoolProperty property) {
        return this.checkPresent(slot, property) ? getBit(this.bools, slot) : property.initial;
    }

    /** @throws IllegalStateException if the value {@link #isNull}. */
    public int get(int slot, IntProperty property) {
        return this.checkPresent(slot, property) ? this.ints[slot] : property.initial;
    }

    @SuppressWarnings("unchecked")
    public <T> @Nullable T get(int slot, ObjectProperty<T> property) {
        return this.isPresent(slot) ? (T) this.objects[slot] : property.initial;
    }

    private boolean checkPresent(int slot, StyleProperty<?> property) {
        if (this.isNull(slot, property)) {
            throw new IllegalStateException("Style property " + property + " is null; check isNull first.");
        }
        return this.isPresent(slot);
    }

    void set(int slot, boolean value) {
        this.bools = setBit(this.bools, slot, value);
        this.present = setBit(this.present, slot, true);
    }

    void set(int slot, int value) {
        if (slot >= this.ints.length) {
            this.ints = Arrays.copyOf(this.ints, Math.max(slot + 1, this.ints.length * 2));
        }
        this.ints[slot] = value;
        this.present = setBit(this.present, slot, true);
    }

    void set(int slot, Object value) {
        if (slot >= this.objects.length) {
            this.objects = Arrays.copyOf(this.objects, Math.max(slot + 1, this.objects.length * 2));
        }
        this.objects[slot] = value;
        this.present = setBit(this.present, slot, true);
    }

    /** Leaves the slot without a value. */
    void clear(int slot) {
        this.present = setBit(this.present, slot, false);
        if (slot < this.objects.length) {
            this.objects[slot] = null;
        }
    }

    /** Sets the slot to what the property has in a slot of another list. */
    void set(int slot, StyleProperty<?> property, StyleSlots from, int fromSlot) {
        if (!from.isPresent(fromSlot)) {
            this.clear(slot);
            return;
        }
        switch (property) {
            case BoolProperty p -> this.set(slot, from.get(fromSlot, p));
            case IntProperty p -> this.set(slot, from.get(fromSlot, p));
            case ObjectProperty<?> p -> this.set(slot, from.get(fromSlot, p));
        }
    }

    /** Sets the slot to the property's value in the style. */
    public void set(int slot, StyleProperty<?> property, Style style) {
        if (style.isNull(property)) {
            this.clear(slot);
            return;
        }
        switch (property) {
            case BoolProperty p -> this.set(slot, style.get(p));
            case IntProperty p -> this.set(slot, style.get(p));
            case ObjectProperty<?> p -> this.set(slot, style.get(p));
        }
    }

    /** Whether the slot has the property's value in the style. */
    public boolean matches(int slot, StyleProperty<?> property, Style style) {
        boolean isNull = this.isNull(slot, property);
        if (isNull || style.isNull(property)) {
            return isNull == style.isNull(property);
        }
        return switch (property) {
            case BoolProperty p -> this.get(slot, p) == style.get(p);
            case IntProperty p -> this.get(slot, p) == style.get(p);
            case ObjectProperty<?> p -> Objects.equals(this.get(slot, p), style.get(p));
        };
    }

    /** The property with its value in the slot, as text. */
    public String describe(int slot, StyleProperty<?> property) {
        if (this.isNull(slot, property)) {
            return property + "=null";
        }
        return property + "=" + switch (property) {
            case BoolProperty p -> String.valueOf(this.get(slot, p));
            case IntProperty p -> String.valueOf(this.get(slot, p));
            case ObjectProperty<?> p -> String.valueOf(this.get(slot, p));
        };
    }
}
