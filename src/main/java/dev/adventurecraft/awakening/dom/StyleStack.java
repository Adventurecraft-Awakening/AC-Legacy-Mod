package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Objects;

/**
 * The current style during a walk, as a stack like ImGui's PushStyleVar: pushing a value saves the
 * one it replaces, popping restores it. Reading a property is an array lookup.
 * <p>
 * Not thread-safe: a walk's stack belongs to its {@link Formatter}. It hands out its own copy of
 * an {@link ObjectProperty#isUnshared() unshared} value, made on the first read and kept while the
 * value stays the same, so a rule may hold one shared instance.
 */
public final class StyleStack implements Style {

    /** In an object slot: no rule on the stack sets the property; its value is the initial one. */
    static final Object UNSET = new Object() {
        public @Override String toString() {
            return "unset";
        }
    };

    /** In an object slot: the property is set to null. */
    static final Object NULL = new Object() {
        public @Override String toString() {
            return "null";
        }
    };

    // One slot per property id. The object slot is UNSET, NULL, an object property's value, or,
    // for a primitive property that has a value, Java null with the value in `primitives`.
    private long[] primitives = new long[0];
    private @Nullable Object[] objects = new Object[0];

    private int[] savedIds = new int[8];
    private long[] savedPrimitives = new long[8];
    private @Nullable Object[] savedObjects = new Object[8];
    private int depth;

    /** False for a stack that may be shared, which copies an unshared value on every read. */
    private final boolean keepsCopies;
    // By property id: the unshared value last read and this stack's copy of it.
    private @Nullable Object[] copySources = new Object[0];
    private @Nullable Object[] copies = new Object[0];

    public StyleStack() {
        this(true);
    }

    StyleStack(boolean keepsCopies) {
        this.keepsCopies = keepsCopies;
    }

    public @Override boolean get(BoolProperty property) {
        Object slot = this.slot(property);
        if (slot == UNSET && !property.canBeNull()) {
            return property.initial;
        }
        return BoolProperty.decode(this.primitive(property, slot));
    }

    public @Override int get(IntProperty property) {
        Object slot = this.slot(property);
        if (slot == UNSET && !property.canBeNull()) {
            return property.initial;
        }
        return IntProperty.decode(this.primitive(property, slot));
    }

    @SuppressWarnings("unchecked")
    public @Override <T> @Nullable T get(ObjectProperty<T> property) {
        Object slot = this.slot(property);
        T value;
        if (slot == UNSET) {
            value = property.initial;
        }
        else if (slot == NULL) {
            value = null;
        }
        else {
            value = (T) slot;
        }
        if (value == null || property.copy == null) {
            return value;
        }
        return this.copyOf(property, value);
    }

    @SuppressWarnings("unchecked")
    private <T> T copyOf(ObjectProperty<T> property, T value) {
        if (!this.keepsCopies) {
            return property.copy.apply(value);
        }
        int id = property.id;
        if (id >= this.copies.length) {
            this.copySources = Arrays.copyOf(this.copySources, id + 1);
            this.copies = Arrays.copyOf(this.copies, id + 1);
        }
        if (this.copySources[id] == value) {
            return (T) this.copies[id];
        }
        T copy = property.copy.apply(value);
        this.copySources[id] = value;
        this.copies[id] = copy;
        return copy;
    }

    public @Override boolean isNull(StyleProperty<?> property) {
        Object slot = this.slot(property);
        return slot == NULL || (slot == UNSET && property.canBeNull());
    }

    private @Nullable Object slot(StyleProperty<?> property) {
        int id = property.id;
        return id < this.objects.length ? this.objects[id] : UNSET;
    }

    /** The stored value of a primitive property; throws if it is null. */
    private long primitive(StyleProperty<?> property, @Nullable Object slot) {
        if (slot != null) {
            // UNSET for a property that starts as null, or NULL.
            throw new IllegalStateException("Style property " + property + " is null; check isNull first.");
        }
        return this.primitives[property.id];
    }

    /** Pushes the rule's values; pop the returned count to undo it. */
    public int push(StyleRule rule) {
        return rule.pushTo(this);
    }

    /** Pushes one value without allocating; pop 1 to undo it. */
    public void push(BoolProperty property, boolean value) {
        this.pushValue(property, BoolProperty.encode(value), null);
    }

    public void push(BoolProperty property, @Nullable Boolean value) {
        if (value == null) {
            this.pushNull(property);
        }
        else {
            this.pushValue(property, BoolProperty.encode(value), null);
        }
    }

    /** Pushes one value without allocating; pop 1 to undo it. */
    public void push(IntProperty property, int value) {
        this.pushValue(property, IntProperty.encode(value), null);
    }

    public void push(IntProperty property, @Nullable Integer value) {
        if (value == null) {
            this.pushNull(property);
        }
        else {
            this.pushValue(property, IntProperty.encode(value), null);
        }
    }

    /** Pushes one value, null only if the property {@link StyleProperty#canBeNull()}; pop 1 to undo it. */
    public <T> void push(ObjectProperty<T> property, @Nullable T value) {
        if (value == null) {
            this.pushNull(property);
        }
        else {
            this.pushValue(property, 0, value);
        }
    }

    /** Pushes null for a property that {@link StyleProperty#canBeNull()}; pop 1 to undo it. */
    public void pushNull(StyleProperty<?> property) {
        property.checkCanBeNull();
        this.pushValue(property, 0, NULL);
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
            int id = this.savedIds[this.depth];
            this.primitives[id] = this.savedPrimitives[this.depth];
            this.objects[id] = this.savedObjects[this.depth];
            this.savedObjects[this.depth] = null;
        }
    }

    /** Sets a property's slot, saving the old one; the caller has checked the value is allowed. */
    void pushValue(StyleProperty<?> property, long primitive, @Nullable Object object) {
        int id = property.id;
        if (id >= this.objects.length) {
            int oldLength = this.objects.length;
            this.primitives = Arrays.copyOf(this.primitives, id + 1);
            this.objects = Arrays.copyOf(this.objects, id + 1);
            Arrays.fill(this.objects, oldLength, this.objects.length, UNSET);
        }
        if (this.depth == this.savedIds.length) {
            int length = this.depth * 2;
            this.savedIds = Arrays.copyOf(this.savedIds, length);
            this.savedPrimitives = Arrays.copyOf(this.savedPrimitives, length);
            this.savedObjects = Arrays.copyOf(this.savedObjects, length);
        }
        this.savedIds[this.depth] = id;
        this.savedPrimitives[this.depth] = this.primitives[id];
        this.savedObjects[this.depth] = this.objects[id];
        this.depth++;
        this.primitives[id] = primitive;
        this.objects[id] = object;
    }

    /** For {@link StyleRule}: the object slot of a non-null object value, checked. */
    static Object objectSlot(ObjectProperty<?> property, @Nullable Object value) {
        if (value == null) {
            property.checkCanBeNull();
            return NULL;
        }
        return Objects.requireNonNull(value);
    }
}
