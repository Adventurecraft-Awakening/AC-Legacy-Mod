package dev.adventurecraft.awakening.extension.client.render;

import dev.adventurecraft.awakening.common.TextRendererState;
import dev.adventurecraft.awakening.text.TextMeasurer;
import net.minecraft.SharedConstants;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.Textures;
import org.jetbrains.annotations.NotNull;

public interface ExTextRenderer extends TextMeasurer {

    void init(Options var1, String var2, Textures var3);

    int[] getCharWidths();

    int[] getColorPalette();

    static int getShadowColor(int color) {
        int alpha = color & 0xff000000;
        int shadowColor = (color & 0xfcfcfc) >> 2;
        return shadowColor | alpha;
    }

    void drawText(
        CharSequence text,
        int start,
        int end,
        float x,
        float y,
        int color,
        boolean hasShadow,
        float sX,
        float sY,
        int shadow
    );

    default void drawString(CharSequence text, int start, int end, float x, float y, int color, boolean hasShadow) {
        this.drawText(text, start, end, x, y, color, hasShadow, 1.0F, 1.0F, getShadowColor(color));
    }

    default void drawString(CharSequence text, float x, float y, int color, boolean hasShadow) {
        this.drawString(text, 0, text.length(), x, y, color, hasShadow);
    }

    @NotNull TextRendererState createState();

    /**
     * Whether the font draws the char as itself. {@link #getCharIndex} finds a cell for every char
     * below 256, but most of those from 127 up show another glyph, such as a theta for {@code é}.
     * This describes AdventureCraft's font; a texture pack's may differ.
     */
    static boolean hasGlyph(int ch) {
        // ASCII, the letters of font.txt that getCharIndex looks up, and the umlauts that
        // AdventureCraft's font has at their own codes.
        return (ch >= ' ' && ch <= '~') || "¡£ª«¬®ÄÖÜßäöü".indexOf(ch) >= 0;
    }

    default int getCharIndex(int ch) {
        int index = SharedConstants.acceptableLetters.indexOf(ch);
        if (index >= 0 && ch < 176) {
            return index + 32;
        }
        else if (ch < 256) {
            return ch;
        }
        return -1;
    }
}
