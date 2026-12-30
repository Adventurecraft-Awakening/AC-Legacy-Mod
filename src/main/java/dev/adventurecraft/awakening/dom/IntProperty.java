package dev.adventurecraft.awakening.dom;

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
}
