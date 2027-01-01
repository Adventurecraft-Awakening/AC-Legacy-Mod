package dev.adventurecraft.awakening.client.gui.components;

import dev.adventurecraft.awakening.common.TextRect;
import dev.adventurecraft.awakening.common.TextRendererState;
import dev.adventurecraft.awakening.js.CodeColors;
import dev.adventurecraft.awakening.text.LineBreaker;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.text.TextLine;
import dev.adventurecraft.awakening.text.TextMeasurer;

import java.util.ArrayList;
import java.util.List;

/**
 * Texts below each other. Those that are too long go on in more lines, if possible after a comma, so that a
 * parameter stays together with its type.
 */
public final class WrappedText {

    private static final int LINE_HEIGHT = 10;
    /** Tells the lines of one text from the next text. */
    public static final int INDENT = 8;
    private static final int LABEL_GAP = 6;
    /** The space between two texts, to tell them from the lines of one. */
    private static final int TEXT_GAP = 4;

    private final List<Line> lines = new ArrayList<>();
    private int width;
    private int height;

    /** @param label what is in front of the line, or empty */
    private record Line(String label, TextLayout text, TextLine range, int x, int y) {
    }

    /**
     * @param labels what is in front of each text, or empty for nothing
     * @param indent of the lines after the first of a text, such as {@link #INDENT}, or 0
     */
    public WrappedText(
        List<String> labels, List<TextLayout> texts, TextRendererState state, int maxWidth, int indent
    ) {
        int labelWidth = labels.stream()
            .mapToInt(label -> state.measureLiteral(label, 0, label.length()))
            .max().orElse(0);
        int x = labelWidth == 0 ? 0 : labelWidth + LABEL_GAP;
        // Codes such as "§c" are shown in these texts, so they need room.
        TextMeasurer measurer = (text, start, end, lineWidth, newLines) -> {
            int fit = Math.min(end, state.fitLiteral(text, start, (int) Math.min(lineWidth, Integer.MAX_VALUE)));
            return new TextRect(fit - start, state.measureLiteral(text, start, fit));
        };
        for (int i = 0; i < texts.size(); i++) {
            TextLayout text = texts.get(i);
            String label = labels.isEmpty() ? "" : labels.get(i);
            this.height += this.lines.isEmpty() ? 0 : TEXT_GAP;
            int textIndent = state.measure(text) > maxWidth - x ? indent : 0;
            for (TextLine line : LineBreaker.split(text, measurer, Math.max(1, maxWidth - x - textIndent), true)) {
                boolean isFirst = line.start() == 0;
                int lineX = isFirst ? x : x + textIndent;
                this.lines.add(new Line(isFirst ? label : "", text, line, lineX, this.height));
                this.height += LINE_HEIGHT;
                this.width = Math.max(this.width, lineX + line.width());
            }
        }
    }

    public int width() {
        return this.width;
    }

    public int height() {
        return this.height;
    }

    /** How far down a line is. */
    public int offsetOf(int line) {
        return this.lines.get(line).y;
    }

    /** Finds the first line that can be at the top so that the rest still fills the height. */
    public int findLastPage(int maxHeight) {
        int first = 0;
        while (first < this.lines.size() - 1 && this.height - this.offsetOf(first) > maxHeight) {
            first++;
        }
        return first;
    }

    /**
     * Draws the lines that fit in the height.
     *
     * @param first the line at the top
     * @param color of the text that has no color of its own
     */
    public void draw(TextRendererState state, int x, int y, int first, int maxHeight, int color) {
        int top = this.offsetOf(first);
        for (Line line : this.lines.subList(first, this.lines.size())) {
            if (line.y - top + LINE_HEIGHT > maxHeight) {
                break;
            }
            int lineY = y + line.y - top;
            if (!line.label.isEmpty()) {
                state.setColor(CodeColors.COMMENT);
                state.setShadowToColor();
                state.resetFormat();
                state.drawText(line.label, x, lineY);
            }
            state.drawText(line.text, line.range.start(), line.range.end(), x + line.x, lineY, color);
        }
    }
}
