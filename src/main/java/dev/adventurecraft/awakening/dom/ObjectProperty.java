package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.Nullable;

import java.util.function.UnaryOperator;

/**
 * A style property holding an object; null only if it {@link #canBeNull()}. Its values may be
 * unshared: not thread-safe, so a {@link Style} hands out copies of them, see {@link #copy}.
 */
public final class ObjectProperty<T> extends StyleProperty<T> {

    /** The initial value; null exactly when the property can be null. */
    final @Nullable T initial;

    /** Copies an unshared value; null for a property whose values can be shared. */
    final @Nullable UnaryOperator<T> copy;

    ObjectProperty(String name, boolean canBeNull, @Nullable T initial, @Nullable UnaryOperator<T> copy) {
        super(name, canBeNull);
        this.initial = initial;
        this.copy = copy;
    }

    /** Whether values are not thread-safe, so that a {@link Style} hands out copies. */
    public boolean isUnshared() {
        return this.copy != null;
    }

    @Override
    String describe(long primitive, @Nullable Object object) {
        return String.valueOf(object);
    }
}
