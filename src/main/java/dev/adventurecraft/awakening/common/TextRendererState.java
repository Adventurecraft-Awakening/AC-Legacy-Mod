package dev.adventurecraft.awakening.common;

import dev.adventurecraft.awakening.chat.ChatFormat;
import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.extension.client.render.ExTesselator;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.Rect;
import dev.adventurecraft.awakening.text.StyleBatch;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.text.TextMeasurer;
import dev.adventurecraft.awakening.util.DrawUtil;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.Tesselator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class TextRendererState implements TextMeasurer {

    private static final TextLayout ELLIPSIS =
        TextLayout.of(Node.text("...", ChatFormat.GRAY.toStyle()), StyleSchema.DRAWN);

    private final Font font;
    private @Nullable Tesselator tesselator;

    private int color;
    private int activeColor;
    private int shadow;
    private int activeShadow;

    private float shadowOffsetX, shadowOffsetY;

    /** The lines under the text so far. They have no texture, so they are drawn after it. */
    private final List<Line> lines = new ArrayList<>();

    private record Line(Rect rect, int color) {
    }

    public TextRendererState(Font font) {
        this.font = font;
    }

    public @NotNull TextRect measureText(CharSequence text, int start, int end, long maxWidth, boolean newLines) {
        return ((ExTextRenderer) this.font).measureText(text, start, end, maxWidth, newLines);
    }

    /** The width of text whose {@code §} codes are shown instead of applied, as in a {@link TextLayout}. */
    public int measureLiteral(CharSequence text, int start, int end) {
        validateCharSequence(text, start, end);
        var font = (ExTextRenderer) this.font;
        int[] widthLookup = font.getCharWidths();
        int width = 0;
        for (int i = start; i < end; i++) {
            int ch = ExTextRenderer.getCharIndex(text.charAt(i));
            width += ch == -1 ? 0 : widthLookup[ch];
        }
        return width;
    }

    /** Like {@link #measureText}, but for a {@link TextLayout}. */
    public TextRect measureLiteral(CharSequence text, int start, int end, long maxWidth, boolean newLines) {
        int width = 0;
        for (int i = start; i < end; i++) {
            if (newLines && text.charAt(i) == '\n') {
                return new TextRect(i + 1 - start, width); // It ends the line, so it needs no room.
            }
            width += this.measureLiteral(text, i, i + 1);
            if (width > maxWidth) {
                return new TextRect(i - start, width);
            }
        }
        return new TextRect(end - start, width);
    }

    public int measure(TextLayout layout) {
        return this.measureLiteral(layout.text(), 0, layout.text().length());
    }

    /** Cuts text that is wider than the space, and ends it with a gray "..." if that fits. */
    public TextLayout cut(TextLayout layout, int maxWidth) {
        if (this.measure(layout) <= maxWidth) {
            return layout;
        }
        int space = maxWidth - this.measure(ELLIPSIS);
        if (space < 0) {
            return layout.part(0, 0);
        }
        String text = layout.text();
        int end = this.measureLiteral(text, 0, text.length(), space, false).charCount();
        return TextLayout.of(ListNode.of(layout.part(0, end), ELLIPSIS), StyleSchema.DRAWN);
    }

    public void bindTexture() {
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.font.fontTexture);
    }

    private @NotNull Tesselator assertBegun() {
        if (this.tesselator == null) {
            throw new AssertionError("not started");
        }
        return this.tesselator;
    }

    public void begin(Tesselator tesselator) {
        Objects.requireNonNull(tesselator);
        if (this.tesselator != null) {
            throw new AssertionError("already started");
        }
        this.bindTexture();

        this.tesselator = tesselator;
        this.tesselator.begin();

        this.resetFormat();
    }

    public void end() {
        Tesselator ts = this.assertBegun();
        ts.end();
        this.tesselator = null;

        if (!this.lines.isEmpty()) {
            DrawUtil.beginFill(ts);
            for (Line line : this.lines) {
                DrawUtil.fillRect(ts, line.rect, line.color);
            }
            DrawUtil.endFill(ts);
            this.lines.clear();
        }
    }

    public TextRect drawText(CharSequence text, int start, int end, float x, float y) {
        return this.drawText(text, start, end, x, y, false, false);
    }

    /**
     * Apply formatting without rendering text.
     */
    public TextRect formatText(CharSequence text, int start, int end) {
        return this.drawText(text, start, end, 0, 0, true, false);
    }

    /** @param isLiteral whether to show {@code §} codes instead of applying them */
    private TextRect drawText(
        CharSequence text,
        int start,
        int end,
        float x,
        float y,
        boolean formatOnly,
        boolean isLiteral
    ) {
        if (text == null) {
            return TextRect.EMPTY;
        }
        if (end - start == 0) {
            return TextRect.EMPTY;
        }
        validateCharSequence(text, start, end);

        formatOnly = formatOnly || (Rgba.getAlpha(this.activeColor) == 0);

        var exTs = (ExTesselator) assertBegun();
        exTs.ac$color8(this.activeColor);

        var font = (ExTextRenderer) this.font;
        int[] colorPalette = font.getColorPalette();
        int[] widthLookup = font.getCharWidths();

        int xOff = 0;

        for (int i = start; i < end; ++i) {
            if (!isLiteral && ChatFormat.isLegacyCode(text, i, end)) {
                ChatFormat format = ChatFormat.getByLegacyCode(text.charAt(i + 1));
                if (format == ChatFormat.RESET) {
                    this.resetFormat();
                }
                else {
                    int colorIndex = format.ordinal();
                    this.activeColor = Rgba.withRgb(this.activeColor, colorPalette[colorIndex]);
                    if (this.hasShadow()) {
                        this.activeShadow = Rgba.withRgb(this.activeShadow, colorPalette[colorIndex + 16]);
                    }
                }
                if (!this.hasShadow()) {
                    // With a shadow, each char sets its colors.
                    exTs.ac$color8(this.activeColor);
                }
                i++; // skip the format code digit
                continue;
            }

            if (formatOnly) {
                continue;
            }

            int ch = ExTextRenderer.getCharIndex(text.charAt(i));
            if (ch == -1) {
                continue;
            }

            int column = ch % 16 * 8;
            int row = ch / 16 * 8;
            if (this.hasShadow()) {
                exTs.ac$color8(this.activeShadow);
                drawChar(exTs, column, row, xOff + x + this.shadowOffsetX, y + this.shadowOffsetY);
                exTs.ac$color8(this.activeColor);
            }
            drawChar(exTs, column, row, xOff + x, y);
            xOff += widthLookup[ch];
        }
        return new TextRect(end - start, xOff);
    }

    public TextRect drawText(CharSequence text, float x, float y) {
        return this.drawText(text, 0, text.length(), x, y);
    }

    /** See {@link #drawText(TextLayout, int, int, float, float, int)}. */
    public TextRect drawText(TextLayout layout, float x, float y, int color) {
        return this.drawText(layout, 0, layout.text().length(), x, y, color);
    }

    /**
     * Draws a part of a layout of {@link StyleSchema#DRAWN}. The layout has already read the {@code §} codes, so
     * those that are still in its text are shown. Measure it with {@link #measure}.
     *
     * @param color the color of text without one of its own. All of the text gets its alpha.
     */
    public TextRect drawText(TextLayout layout, int start, int end, float x, float y, int color) {
        StyleBatch styles = layout.styles();
        int alpha = Rgba.getAlpha(color);
        int width = 0;
        for (int from = start; from < end; ) {
            int span = layout.spanAt(from);
            int to = Math.min(layout.spanEnd(span), end);

            this.setColor(styles.isNull(span, Style.COLOR) ? color : Rgba.withAlpha(styles.get(span, Style.COLOR), alpha));
            if (styles.isNull(span, Style.SHADOW_COLOR)) {
                this.setShadowToColor();
            }
            else {
                this.setShadow(Rgba.withAlpha(styles.get(span, Style.SHADOW_COLOR), alpha));
            }
            this.resetFormat();

            int spanWidth = this.drawText(layout.text(), from, to, x + width, y, false, true).width();
            if (styles.get(span, Style.UNDERLINED)) {
                int lineColor = this.activeColor;
                int lineShadow = this.activeShadow;
                if (!styles.isNull(span, Style.UNDERLINE_COLOR)) {
                    lineColor = Rgba.withAlpha(styles.get(span, Style.UNDERLINE_COLOR), alpha);
                    lineShadow = ExTextRenderer.getShadowColor(lineColor);
                }
                var line = new Rect(x + width, y + 8, spanWidth, 1);
                var shadow = new Rect(line.x + this.shadowOffsetX, line.y + this.shadowOffsetY, line.w, line.h);
                this.lines.add(new Line(shadow, lineShadow));
                this.lines.add(new Line(line, lineColor));
            }
            width += spanWidth;
            from = to;
        }
        return new TextRect(end - start, width);
    }

    public void setColor(int color) {
        this.color = color;
    }

    public void setShadow(int color) {
        this.shadow = color;
    }

    public void setShadowToColor() {
        this.shadow = ExTextRenderer.getShadowColor(this.color);
    }

    public void resetFormat() {
        this.activeColor = this.color;
        this.activeShadow = this.shadow;
    }

    public boolean hasShadow() {
        return Rgba.getAlpha(this.activeShadow) != 0;
    }

    public void setShadowOffsetX(float offsetX) {
        this.shadowOffsetX = offsetX;
    }

    public void setShadowOffsetY(float offsetY) {
        this.shadowOffsetY = offsetY;
    }

    public void setShadowOffset(float offsetX, float offsetY) {
        this.setShadowOffsetX(offsetX);
        this.setShadowOffsetY(offsetY);
    }

    @Override
    public boolean equals(Object o) {
        if (o instanceof TextRendererState other) {
            return Objects.equals(this.font, other.font);
        }
        return false;
    }

    @Override
    public int hashCode() {
        return this.font.hashCode();
    }

    private static void drawChar(ExTesselator ts, int column, int row, float x, float y) {
        float u = column / 128f;
        float v = row / 128f;
        float f = 7.99f;
        float t = f / 128f;
        ts.ac$vertexUV(x, y + f, 0, u, v + t);
        ts.ac$vertexUV(x + f, y + f, 0, u + t, v + t);
        ts.ac$vertexUV(x + f, y, 0, u + t, v);
        ts.ac$vertexUV(x, y, 0, u, v);
    }

    public static void validateCharSequence(CharSequence text, int start, int end) {
        if (start > text.length()) {
            throw new IllegalArgumentException(String.format(
                "start (%d) exceeds text length (%d).",
                start,
                text.length()
            ));
        }
        if (end > text.length()) {
            throw new IllegalArgumentException(String.format("end (%d) exceeds text length (%d).", end, text.length()));
        }
        if ((end - start) > text.length()) {
            throw new IllegalArgumentException(String.format(
                "(end (%d) - start (%d)) exceeds text length (%d).",
                end,
                start,
                text.length()
            ));
        }
    }
}
