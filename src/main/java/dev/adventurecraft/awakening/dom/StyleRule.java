package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Immutable property values to set over the current style.
 * A property the rule does not set is inherited, similar to Cascading-Style-Sheets.
 */
public final class StyleRule {

    public static final StyleRule EMPTY = new StyleRule(new StyleProperty<?>[0], new long[0], new Object[0]);

    // Parallel arrays, one entry per property set, holding slots as StyleStack stores them.
    private final StyleProperty<?>[] properties;
    private final long[] primitives;
    private final @Nullable Object[] objects;

    private StyleRule(StyleProperty<?>[] properties, long[] primitives, @Nullable Object[] objects) {
        this.properties = properties;
        this.primitives = primitives;
        this.objects = objects;
    }

    public static StyleRule of(BoolProperty property, boolean value) {
        return EMPTY.with(property, value);
    }

    public static StyleRule of(IntProperty property, int value) {
        return EMPTY.with(property, value);
    }

    public static <T> StyleRule of(ObjectProperty<T> property, @Nullable T value) {
        return EMPTY.with(property, value);
    }

    public static StyleRule ofNull(StyleProperty<?> property) {
        return EMPTY.withNull(property);
    }

    /** This rule with the property set to the value, replacing any value it had. */
    public StyleRule with(BoolProperty property, boolean value) {
        return this.withSlot(property, BoolProperty.encode(value), null);
    }

    public StyleRule with(BoolProperty property, @Nullable Boolean value) {
        if (value == null) {
            return this.withNull(property);
        }
        return this.withSlot(property, BoolProperty.encode(value), null);
    }

    /** This rule with the property set to the value, replacing any value it had. */
    public StyleRule with(IntProperty property, int value) {
        return this.withSlot(property, IntProperty.encode(value), null);
    }

    public StyleRule with(IntProperty property, @Nullable Integer value) {
        if (value == null) {
            return this.withNull(property);
        }
        return this.withSlot(property, IntProperty.encode(value), null);
    }

    /**
     * This rule with the property set to the value, replacing any value it had. The value may be
     * null only if the property {@link StyleProperty#canBeNull()}.
     */
    public <T> StyleRule with(ObjectProperty<T> property, @Nullable T value) {
        return this.withSlot(property, 0, StyleStack.objectSlot(property, value));
    }

    /** This rule with the property set to null, which it must {@link StyleProperty#canBeNull()}. */
    public StyleRule withNull(StyleProperty<?> property) {
        property.checkCanBeNull();
        return this.withSlot(property, 0, StyleStack.NULL);
    }

    /** This rule's values set over the base rule's: a property set by both takes this one. */
    public StyleRule applyTo(StyleRule base) {
        if (this.isEmpty()) {
            return base;
        }
        if (base.isEmpty()) {
            return this;
        }
        StyleRule result = base;
        for (int i = 0; i < this.properties.length; i++) {
            result = result.withSlot(this.properties[i], this.primitives[i], this.objects[i]);
        }
        return result;
    }

    public boolean isEmpty() {
        return this.properties.length == 0;
    }

    /**
     * The style this rule gives over initial values, for use outside a walk. It can be shared
     * between threads, so it copies an unshared value on every read rather than keeping one.
     */
    public Style resolve() {
        var stack = new StyleStack(false);
        stack.push(this);
        return stack;
    }

    /** Pushes the values onto the stack; pop the returned count to undo it. */
    int pushTo(StyleStack stack) {
        for (int i = 0; i < this.properties.length; i++) {
            stack.pushValue(this.properties[i], this.primitives[i], this.objects[i]);
        }
        return this.properties.length;
    }

    private StyleRule withSlot(StyleProperty<?> property, long primitive, @Nullable Object object) {
        int i = this.indexOf(property);
        if (i >= 0) {
            long[] primitives = this.primitives.clone();
            Object[] objects = this.objects.clone();
            primitives[i] = primitive;
            objects[i] = object;
            return new StyleRule(this.properties, primitives, objects);
        }
        int n = this.properties.length;
        StyleProperty<?>[] properties = Arrays.copyOf(this.properties, n + 1);
        long[] primitives = Arrays.copyOf(this.primitives, n + 1);
        Object[] objects = Arrays.copyOf(this.objects, n + 1);
        properties[n] = property;
        primitives[n] = primitive;
        objects[n] = object;
        return new StyleRule(properties, primitives, objects);
    }

    private int indexOf(StyleProperty<?> property) {
        for (int i = 0; i < this.properties.length; i++) {
            if (this.properties[i] == property) {
                return i;
            }
        }
        return -1;
    }

    public @Override @NotNull String toString() {
        var builder = new StringBuilder("{");
        for (int i = 0; i < this.properties.length; i++) {
            if (i > 0) {
                builder.append(", ");
            }
            StyleProperty<?> property = this.properties[i];
            Object object = this.objects[i];
            String value = object == StyleStack.NULL ? "null" : property.describe(this.primitives[i], object);
            builder.append(property).append('=').append(value);
        }
        return builder.append('}').toString();
    }
}
