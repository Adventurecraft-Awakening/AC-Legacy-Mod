package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * The current style during a walk, as a stack like ImGui's PushStyleVar: pushing a value saves the
 * one it replaces, popping restores it. Reading a property is an array lookup.
 * <p>
 * Not thread-safe: a walk's stack belongs to its {@link Formatter}.
 */
public final class StyleStack implements Style {

    /** The current values, by property id. */
    private final StyleSlots values = new StyleSlots();

    /** The property of each push, and the value that it replaced. */
    private StyleProperty<?>[] savedProperties = new StyleProperty<?>[8];
    private final StyleSlots savedValues = new StyleSlots();
    private int depth;

    public @Override boolean get(BoolProperty property) {
        return this.values.get(property.id, property);
    }

    public @Override int get(IntProperty property) {
        return this.values.get(property.id, property);
    }

    public @Override <T> @Nullable T get(ObjectProperty<T> property) {
        return this.values.get(property.id, property);
    }

    public @Override boolean isNull(StyleProperty<?> property) {
        return this.values.isNull(property.id, property);
    }

    /** Pushes the values; pop the returned count to undo it. */
    public int push(StyleRule rule) {
        return rule.pushTo(this);
    }

    /** Pushes one value without allocating; pop 1 to undo it. */
    public void push(BoolProperty property, boolean value) {
        this.save(property);
        this.values.set(property.id, value);
    }

    public void push(BoolProperty property, @Nullable Boolean value) {
        if (value == null) {
            this.pushNull(property);
        }
        else {
            this.push(property, value.booleanValue());
        }
    }

    /** Pushes one value without allocating; pop 1 to undo it. */
    public void push(IntProperty property, int value) {
        this.save(property);
        this.values.set(property.id, value);
    }

    public void push(IntProperty property, @Nullable Integer value) {
        if (value == null) {
            this.pushNull(property);
        }
        else {
            this.push(property, value.intValue());
        }
    }

    /** Pushes one value, null only if the property {@link StyleProperty#canBeNull()}; pop 1 to undo it. */
    public <T> void push(ObjectProperty<T> property, @Nullable T value) {
        if (value == null) {
            this.pushNull(property);
        }
        else {
            this.save(property);
            this.values.set(property.id, value);
        }
    }

    /** Pushes null for a property that {@link StyleProperty#canBeNull()}; pop 1 to undo it. */
    public void pushNull(StyleProperty<?> property) {
        property.checkCanBeNull();
        this.save(property);
        this.values.clear(property.id);
    }

    /** The number of values pushed and not yet popped. */
    public int depth() {
        return this.depth;
    }

    /** Restores the values replaced by the last {@code count} pushes. */
    public void pop(int count) {
        if (count > this.depth) {
            throw new IllegalStateException("Popped " + count + " of " + this.depth + " pushed values.");
        }
        for (int i = 0; i < count; i++) {
            this.depth--;
            StyleProperty<?> property = this.savedProperties[this.depth];
            this.values.set(property.id, property, this.savedValues, this.depth);
            this.savedValues.clear(this.depth);
        }
    }

    /** Pushes the value that the property has in the slot; the list only holds allowed ones. */
    void push(StyleProperty<?> property, StyleSlots from, int slot) {
        this.save(property);
        this.values.set(property.id, property, from, slot);
    }

    /** Saves the property's value, for {@link #pop} to restore. */
    private void save(StyleProperty<?> property) {
        if (this.depth == this.savedProperties.length) {
            this.savedProperties = Arrays.copyOf(this.savedProperties, this.depth * 2);
        }
        this.savedProperties[this.depth] = property;
        this.savedValues.set(this.depth, property, this.values, property.id);
        this.depth++;
    }
}
