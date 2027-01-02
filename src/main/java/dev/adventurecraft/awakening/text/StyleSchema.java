package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleProperty;

import java.util.Arrays;
import java.util.List;

/** The style properties that a {@link StyleBatch} has a column for, in order. */
public final class StyleSchema {

    /** The properties that the game draws; a change in another one starts no span. */
    public static final StyleSchema DRAWN =
        new StyleSchema(List.of(Style.COLOR, Style.SHADOW_COLOR, Style.UNDERLINED, Style.UNDERLINE_COLOR));

    private final StyleProperty<?>[] properties;

    public StyleSchema(List<? extends StyleProperty<?>> properties) {
        this.properties = properties.toArray(StyleProperty<?>[]::new);
    }

    public int size() {
        return this.properties.length;
    }

    public StyleProperty<?> property(int column) {
        return this.properties[column];
    }

    /** The property's column, or -1 if it is not kept. */
    public int columnOf(StyleProperty<?> property) {
        for (int i = 0; i < this.properties.length; i++) {
            if (this.properties[i] == property) {
                return i;
            }
        }
        return -1;
    }

    public @Override String toString() {
        return "style-schema" + Arrays.toString(this.properties);
    }
}
