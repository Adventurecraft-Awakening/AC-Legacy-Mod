package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.Nullable;

/** A boolean style property, stored unboxed; one that {@link #canBeNull()} is three-state. */
public final class BoolProperty extends StyleProperty<Boolean> {

    /** The initial value of a property that cannot be null. */
    final boolean initial;

    BoolProperty(String name, boolean canBeNull, boolean initial) {
        super(name, canBeNull);
        this.initial = initial;
    }

    static long encode(boolean value) {
        return value ? 1 : 0;
    }

    static boolean decode(long primitive) {
        return primitive != 0;
    }

    @Override
    String describe(long primitive, @Nullable Object object) {
        return String.valueOf(decode(primitive));
    }
}
