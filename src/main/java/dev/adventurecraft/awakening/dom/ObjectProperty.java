package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.Nullable;


/**
 * A style property holding an object; null only if it {@link #canBeNull()}. Its values must be safe to share between
 * threads, as rules and layouts are, so no {@code NumberFormat}.
 */
public final class ObjectProperty<T> extends StyleProperty<T> {

    /** The initial value; null exactly when the property can be null. */
    final @Nullable T initial;

    ObjectProperty(String name, boolean canBeNull, @Nullable T initial) {
        super(name, canBeNull);
        this.initial = initial;
    }

    @Override
    String describe(long primitive, @Nullable Object object) {
        return String.valueOf(object);
    }
}
