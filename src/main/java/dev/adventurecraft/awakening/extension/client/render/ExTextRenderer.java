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
     * The font's cell for the char, or -1 if it has none. Maps depend on the cells that AdventureCraft
     * chose, even where they show another glyph, such as a theta for {@code é}.
     */
    static int getCharIndex(int ch) {
        // AdventureCraft's font has umlauts at their own codes here, and at those of their UTF-8 bytes,
        // for text that was misread as Latin-1.
        if (ch >= 176 && ch <= 255) {
            return ch;
        }
        int index = SharedConstants.acceptableLetters.indexOf(ch);
        if (index >= 0) {
            return index + 32;
        }
        return ch < 256 ? ch : -1;
    }

    /** Whether AdventureCraft's font draws the char as itself, and not as another glyph. */
    static boolean hasGlyph(int ch) {
        if (ch >= 176 && ch <= 255) {
            return "ÄÖÜßäöü".indexOf(ch) >= 0;
        }
        return ch == '`' || SharedConstants.acceptableLetters.indexOf(ch) >= 0; // font.txt lacks the backtick.
    }
}
