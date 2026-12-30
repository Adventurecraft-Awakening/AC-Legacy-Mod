package dev.adventurecraft.awakening.dom;

/** A boolean style property, stored unboxed; one that {@link #canBeNull()} is three-state. */
public final class BoolProperty extends StyleProperty<Boolean> {

    /** The initial value of a property that cannot be null. */
    final boolean initial;

    BoolProperty(String name, boolean canBeNull, boolean initial) {
        super(name, canBeNull);
        this.initial = initial;
    }
}
