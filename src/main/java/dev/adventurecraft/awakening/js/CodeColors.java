package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.image.Rgba;

/** The colors of code, in chat, in its suggestions and in results. NBT has them too. */
public final class CodeColors {

    public static final int KEYWORD = Rgba.fromRgb8(0xd0, 0x9c, 0xff);
    public static final int STRING = Rgba.fromRgb8(0xff, 0xa8, 0x70);
    public static final int NUMBER = Rgba.fromRgb8(0xb5, 0xce, 0xa8);
    public static final int REGEXP = Rgba.fromRgb8(0xff, 0x90, 0xb0);
    /** One of several chars, such as "[a-z]" and ".". */
    public static final int REGEXP_SET = Rgba.fromRgb8(0xff, 0xd8, 0x60);
    public static final int REGEXP_ESCAPE = Rgba.fromRgb8(0x60, 0xd0, 0xc0);
    public static final int COMMENT = Rgba.fromRgb8(0x88, 0x88, 0x88);
    public static final int FUNCTION = Rgba.fromRgb8(0x80, 0xc0, 0xff);
    /** The names in an object, and members that aren't functions, getters or setters. */
    public static final int PROPERTY = Rgba.fromRgb8(0x96, 0xf0, 0xf4);
    /** Members that can't change, such as Math.PI. */
    public static final int CONSTANT = Rgba.fromRgb8(0xff, 0xb8, 0xca);
    /** See {@link TypeLabel} for which types are which. */
    public static final int PRIMITIVE = Rgba.fromRgb8(0x60, 0xd0, 0xc0);
    public static final int CLASS = Rgba.fromRgb8(0x78, 0xdc, 0x64);
    public static final int INTERFACE = Rgba.fromRgb8(0xe4, 0xe1, 0x58);
    public static final int CLOSURE = Rgba.fromRgb8(0xc3, 0x96, 0xff);
    /** The words of a command, such as "/undostack clear". */
    public static final int COMMAND = FUNCTION;
    /** The objects and classes that the game gives to scripts. */
    public static final int GAME = Rgba.fromRgb8(0xff, 0xf0, 0xa8);
    public static final int ERROR = Rgba.fromRgb8(0xff, 0x55, 0x55);

    private CodeColors() {
    }

    /** Makes a color less prominent than others of its kind. */
    public static int darken(int color) {
        return Rgba.scale(color, 0.6F);
    }

    /** Writes text in a color. */
    public static void write(Formatter out, String text, int color) {
        out.push(Style.COLOR, color);
        out.write(text);
        out.pop(1);
    }
}
