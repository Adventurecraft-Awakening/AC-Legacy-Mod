package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;

/**
 * A style property, like a CSS property. A {@link StyleRule} sets it for a subtree, children
 * inherit it, and a {@link Style} gives its value at a point of the walk. Declare one as a
 * constant next to the code that reads it. Each subclass stores its values in their own type:
 * primitive ones in a {@code long}, so they are never boxed.
 * <p>
 * A property that {@link #canBeNull()} starts as null and may be set to null, such as a color
 * that may be absent; any other property always has a value.
 *
 * @param <T> the type of the value.
 */
public abstract sealed class StyleProperty<T> permits BoolProperty, IntProperty, ObjectProperty {

    private static final AtomicInteger NEXT_ID = new AtomicInteger();

    /** Index of this property in a {@link StyleStack}. */
    final int id;

    private final String name;
    private final boolean canBeNull;

    StyleProperty(String name, boolean canBeNull) {
        this.id = NEXT_ID.getAndIncrement();
        this.name = name;
        this.canBeNull = canBeNull;
    }

    /** A bool property that is never null. */
    public static BoolProperty ofBoolean(String name, boolean initial) {
        return new BoolProperty(name, false, initial);
    }

    /** A bool property that starts as null: true, false or null. */
    public static BoolProperty ofOptionalBoolean(String name) {
        return new BoolProperty(name, true, false);
    }

    /** An int property that is never null. */
    public static IntProperty ofInt(String name, int initial) {
        return new IntProperty(name, false, initial);
    }

    /** An int property that starts as null, such as a color that may be absent. */
    public static IntProperty ofOptionalInt(String name) {
        return new IntProperty(name, true, 0);
    }

    /** An object property that is never null. */
    public static <T> ObjectProperty<T> of(String name, T initial) {
        return new ObjectProperty<>(name, false, Objects.requireNonNull(initial), null);
    }

    /** An object property that starts as null. */
    public static <T> ObjectProperty<T> ofOptional(String name) {
        return new ObjectProperty<>(name, true, null, null);
    }

    /**
     * An object property that starts as null, whose values are not thread-safe, such as a
     * {@code NumberFormat}. A rule may still hold one shared value: a {@link Style} hands out
     * copies made with {@code copy}, one per walk.
     */
    public static <T> ObjectProperty<T> ofOptionalUnshared(String name, UnaryOperator<T> copy) {
        return new ObjectProperty<>(name, true, null, Objects.requireNonNull(copy));
    }

    /** A small index unique to this property, from 0 up in the order properties are made. */
    public int id() {
        return this.id;
    }

    public String name() {
        return this.name;
    }

    /** Whether the value may be null; such a property starts as null. */
    public boolean canBeNull() {
        return this.canBeNull;
    }

    /** Throws unless this property may be set to null. */
    void checkCanBeNull() {
        if (!this.canBeNull) {
            throw new IllegalArgumentException("Style property " + this.name + " cannot be null.");
        }
    }

    /** A stored value that is not null, as text, for {@link StyleRule#toString()}. */
    abstract String describe(long primitive, @Nullable Object object);

    public @Override @NotNull String toString() {
        return this.name;
    }
}
