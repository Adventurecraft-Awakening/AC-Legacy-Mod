package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Immutable property values to set over the current style.
 * A property the rule does not set is inherited, similar to Cascading-Style-Sheets.
 */
public final class StyleRule {

    public static final StyleRule EMPTY = new StyleRule(new StyleProperty<?>[0], new StyleSlots());

    private final StyleProperty<?>[] properties;
    /** The value of each property, by its index. One without a value is set to null. */
    private final StyleSlots values;

    private StyleRule(StyleProperty<?>[] properties, StyleSlots values) {
        this.properties = properties;
        this.values = values;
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
        int slot = this.slotFor(property);
        StyleSlots values = this.copyFor(slot);
        values.set(slot, value);
        return this.with(slot, property, values);
    }

    public StyleRule with(BoolProperty property, @Nullable Boolean value) {
        return value == null ? this.withNull(property) : this.with(property, value.booleanValue());
    }

    /** This rule with the property set to the value, replacing any value it had. */
    public StyleRule with(IntProperty property, int value) {
        int slot = this.slotFor(property);
        StyleSlots values = this.copyFor(slot);
        values.set(slot, value);
        return this.with(slot, property, values);
    }

    public StyleRule with(IntProperty property, @Nullable Integer value) {
        return value == null ? this.withNull(property) : this.with(property, value.intValue());
    }

    /**
     * This rule with the property set to the value, replacing any value it had. The value may be
     * null only if the property {@link StyleProperty#canBeNull()}.
     */
    public <T> StyleRule with(ObjectProperty<T> property, @Nullable T value) {
        if (value == null) {
            return this.withNull(property);
        }
        int slot = this.slotFor(property);
        StyleSlots values = this.copyFor(slot);
        values.set(slot, value);
        return this.with(slot, property, values);
    }

    /** This rule with the property set to null, which it must {@link StyleProperty#canBeNull()}. */
    public StyleRule withNull(StyleProperty<?> property) {
        property.checkCanBeNull();
        int slot = this.slotFor(property);
        StyleSlots values = this.copyFor(slot);
        values.clear(slot);
        return this.with(slot, property, values);
    }

    public boolean isEmpty() {
        return this.properties.length == 0;
    }

    /** The style this rule gives over initial values, for use outside a walk. It can be shared between threads. */
    public Style resolve() {
        var stack = new StyleStack();
        stack.push(this);
        return stack;
    }

    /** @return how many values were pushed */
    int pushTo(StyleStack stack) {
        for (int i = 0; i < this.properties.length; i++) {
            stack.push(this.properties[i], this.values, i);
        }
        return this.properties.length;
    }

    /** The slot of the property, or the one after the last if it isn't set. */
    private int slotFor(StyleProperty<?> property) {
        int slot = 0;
        while (slot < this.properties.length && this.properties[slot] != property) {
            slot++;
        }
        return slot;
    }

    /** A copy of the values with room for the slot. */
    private StyleSlots copyFor(int slot) {
        return this.values.copy(Math.max(slot + 1, this.properties.length));
    }

    private StyleRule with(int slot, StyleProperty<?> property, StyleSlots values) {
        StyleProperty<?>[] properties = this.properties;
        if (properties.length == 0) {
            properties = property.alone;
        }
        else if (slot == properties.length) {
            properties = Arrays.copyOf(properties, slot + 1);
            properties[slot] = property;
        }
        return new StyleRule(properties, values);
    }

    public @Override @NotNull String toString() {
        var builder = new StringBuilder("{");
        for (int i = 0; i < this.properties.length; i++) {
            if (i > 0) {
                builder.append(", ");
            }
            builder.append(this.values.describe(i, this.properties[i]));
        }
        return builder.append('}').toString();
    }
}
