package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.Nullable;

/** An int style property, stored unboxed. */
public final class IntProperty extends StyleProperty<Integer> {

    /** The initial value of a property that cannot be null. */
    final int initial;

    IntProperty(String name, boolean canBeNull, int initial) {
        super(name, canBeNull);
        this.initial = initial;
    }

    /** The initial value, for a property that cannot be null. */
    public int initial() {
        return this.initial;
    }

    static long encode(int value) {
        return value;
    }

    static int decode(long primitive) {
        return (int) primitive;
    }

    @Override
    String describe(long primitive, @Nullable Object object) {
        return String.valueOf(decode(primitive));
    }
}
