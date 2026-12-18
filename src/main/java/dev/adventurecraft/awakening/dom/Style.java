package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.Nullable;

import java.text.NumberFormat;

/**
 * The values of style properties at a point of the walk, like a CSS computed style:
 * every property has one, its initial value where no rule sets it.
 * During a walk this is the formatter's {@link StyleStack}; read it while handling a run,
 * as the values change during walk. Nodes carry {@link StyleRule}s, which set only some properties.
 * <p>
 * A property that {@link StyleProperty#canBeNull()} may have no value: check {@link #isNull}
 * before reading a primitive one, whose getter throws on null.
 */
public interface Style {

    IntProperty COLOR = StyleProperty.ofOptionalInt("color");
    IntProperty SHADOW_COLOR = StyleProperty.ofOptionalInt("shadow-color");
    BoolProperty BOLD = StyleProperty.ofBoolean("bold", false);
    BoolProperty ITALIC = StyleProperty.ofBoolean("italic", false);
    BoolProperty UNDERLINED = StyleProperty.ofBoolean("underlined", false);
    BoolProperty STRIKETHROUGH = StyleProperty.ofBoolean("strikethrough", false);
    BoolProperty OBFUSCATED = StyleProperty.ofBoolean("obfuscated", false);
    /**
     * Formats every {@link NumberNode}, ahead of {@link NumberNode#SIGNIFICANT_DIGITS}. A
     * {@link NumberFormat} is not thread-safe: don't share one with a walk on another thread.
     */
    ObjectProperty<NumberFormat> NUMBER_FORMAT = StyleProperty.ofOptional("number-format");

    /** Every property at its initial value. */
    Style INITIAL = StyleRule.EMPTY.resolve();

    /** Whether the property has no value here; only one that {@link StyleProperty#canBeNull()} can. */
    boolean isNull(StyleProperty<?> property);

    /** @throws IllegalStateException if the value {@link #isNull}. */
    boolean get(BoolProperty property);

    /** @throws IllegalStateException if the value {@link #isNull}. */
    int get(IntProperty property);

    <T> @Nullable T get(ObjectProperty<T> property);
}
