package dev.adventurecraft.awakening.extension.client.render;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.common.TextRendererState;
import dev.adventurecraft.awakening.text.TextMeasurer;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.Textures;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;

public interface ExTextRenderer extends TextMeasurer {

    /** The char that each cell of AdventureCraft's font shows, or 0 if none does. */
    String FONT_CELLS = readFontCells();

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

    /** Cuts text that is wider than the space, without counting its style codes. */
    default String cutText(String text, int maxWidth) {
        if (this.measureText(text).width() <= maxWidth) {
            return text;
        }
        int space = Math.max(maxWidth - this.measureText("...").width(), 0);
        int end = this.measureText(text, 0, text.length(), space, false).charCount();
        return text.substring(0, end) + "...";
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
        int index = FONT_CELLS.indexOf(ch);
        if (index >= 0) {
            return index;
        }
        return ch < 256 ? ch : -1;
    }

    /** Whether AdventureCraft's font draws the char as itself, and not as another glyph. */
    static boolean hasGlyph(int ch) {
        int index = getCharIndex(ch);
        return ch != 0 && index >= 0 && FONT_CELLS.charAt(index) == ch; // 0 marks the cells without a char.
    }

    private static String readFontCells() {
        String name = ACMod.getResourceName("font/default.txt");
        try (var stream = ExTextRenderer.class.getResourceAsStream(name)) {
            if (stream == null) {
                throw new IllegalStateException("Missing " + name);
            }
            String cells = new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().collect(Collectors.joining());
            if (cells.length() != 256) {
                throw new IllegalStateException(name + " has " + cells.length() + " chars instead of 256");
            }
            return cells.replace('\uFFFD', '\0'); // Marks the cells that show no char.
        }
        catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
