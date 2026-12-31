package dev.adventurecraft.awakening.client.gui.components;

import com.mojang.brigadier.suggestion.Suggestion;
import dev.adventurecraft.awakening.common.TextRendererState;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.IntPoint;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.util.DrawUtil;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.Tesselator;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/** A list of suggestions above a text box, which the mouse and keyboard control like the one of modern vanilla. */
@Environment(EnvType.CLIENT)
public final class SuggestionPopup {

    private static final int MAX_ROWS = 10;
    private static final int ROW_HEIGHT = 10;
    private static final int PADDING = 2;
    private static final int GAP = 6;
    private static final int SCROLLBAR_WIDTH = 2;
    /** The color of names that have no color of their own. */
    public static final int NAME_COLOR = Rgba.fromRgb8(0xe0, 0xe0, 0xe0);
    /** The color of text that has no color of its own, in the details and in the result below the box. */
    public static final int DETAIL_COLOR = Rgba.fromRgb8(0xa8, 0xa8, 0xa8);
    public static final int BACKGROUND_COLOR = Rgba.withAlpha(Rgba.BLACK, 200);

    private static final TextLayout ELLIPSIS = TextLayout.of(Node.text("..."), StyleSchema.DRAWN);

    private List<? extends Suggestion> items = List.of();
    private Function<? super Suggestion, Row> describer;
    /** Filled when a row is first drawn, since most rows never are. */
    private Row[] rows;

    private int selected;
    /** The index of the row at the top. */
    private int scroll;
    private int visibleRows = MAX_ROWS;

    /** Where the list was last drawn. */
    private IntRect bounds = IntRect.zero;
    private @Nullable IntPoint lastMouse;

    /** @param detail the text beside the name */
    public record Row(TextLayout name, TextLayout detail) {
    }

    public void open(List<? extends Suggestion> items, Function<? super Suggestion, Row> describer) {
        this.items = items;
        this.describer = describer;
        this.rows = new Row[items.size()];
        this.selected = 0;
        this.scroll = 0;
        this.bounds = IntRect.zero; // The mouse can't be over rows that aren't drawn yet.
        this.lastMouse = null;
    }

    public void close() {
        this.items = List.of();
    }

    public boolean isOpen() {
        return !this.items.isEmpty();
    }

    public @Nullable Suggestion getSelected() {
        return this.isOpen() ? this.items.get(this.selected) : null;
    }

    /** Moves the selection down the list, or up with a negative amount. It goes on at the other end. */
    public void moveSelection(int amount) {
        if (this.isOpen()) {
            this.selected = Math.floorMod(this.selected + amount, this.items.size());
            this.scroll = Math.clamp(this.scroll, this.selected - this.visibleRows + 1, this.selected);
        }
    }

    /**
     * Scrolls the list down if the mouse is over it, or up with a negative amount. The selection stays.
     *
     * @return whether the mouse is over the list
     */
    public boolean scroll(IntPoint mouse, int amount) {
        if (!this.isOver(mouse)) {
            return false;
        }
        this.scroll = Math.clamp(this.scroll + amount, 0, Math.max(0, this.items.size() - this.visibleRows));
        return true;
    }

    /** Selects the suggestion under the mouse, if there is one. */
    public boolean selectAt(IntPoint mouse) {
        if (!this.isOver(mouse)) {
            return false;
        }
        int row = (mouse.y - this.bounds.top() - PADDING / 2) / ROW_HEIGHT;
        this.selected = this.scroll + Math.clamp(row, 0, this.visibleRows - 1);
        return true;
    }

    private boolean isOver(IntPoint mouse) {
        return this.isOpen() && this.bounds.contains(mouse);
    }

    private Row getRow(int index) {
        if (this.rows[index] == null) {
            this.rows[index] = this.describer.apply(this.items.get(index));
        }
        return this.rows[index];
    }

    /**
     * @param x where the text of the suggestions starts, if there is room
     * @param bottom the lower edge of the list
     */
    public void render(Font font, int x, int bottom, int screenWidth, IntPoint mouse) {
        int rows = Math.min(Math.min(this.items.size(), MAX_ROWS), (bottom - PADDING) / ROW_HEIGHT);
        if (rows <= 0) {
            return;
        }
        this.visibleRows = rows;
        this.scroll = Math.clamp(this.scroll, 0, this.items.size() - rows);

        TextRendererState state = ((ExTextRenderer) font).createState();
        int maxWidth = screenWidth - PADDING * 4;
        int nameWidth = 0;
        int detailWidth = 0;
        for (int i = this.scroll; i < this.scroll + rows; i++) {
            nameWidth = Math.max(nameWidth, state.measure(this.getRow(i).name));
            detailWidth = Math.max(detailWidth, state.measure(this.getRow(i).detail));
        }
        nameWidth = Math.min(nameWidth, maxWidth);
        detailWidth = Math.clamp(detailWidth, 0, Math.max(0, maxWidth - nameWidth - GAP));
        int width = detailWidth == 0 ? nameWidth : nameWidth + GAP + detailWidth;
        boolean hasScrollbar = rows < this.items.size();
        int barWidth = hasScrollbar ? SCROLLBAR_WIDTH + PADDING : 0;
        x = Math.max(PADDING * 2, Math.min(x, screenWidth - PADDING * 2 - width - barWidth));

        int top = bottom - rows * ROW_HEIGHT - PADDING;
        var box = IntRect.fromEdges(x - PADDING, top, x + width + PADDING + barWidth, bottom);
        this.bounds = box;
        if (this.lastMouse != null && !this.lastMouse.equals(mouse)) {
            // Only when it moves, so that a resting mouse doesn't get in the way of the keyboard.
            this.selectAt(mouse);
        }
        this.lastMouse = mouse;

        var ts = Tesselator.instance;
        DrawUtil.beginFill(ts);
        DrawUtil.fillRect(ts, box.asFloat(), BACKGROUND_COLOR);
        int selectedRow = this.selected - this.scroll;
        if (selectedRow >= 0 && selectedRow < rows) {
            var row = new IntRect(box.x, top + PADDING / 2 + selectedRow * ROW_HEIGHT, box.w - barWidth, ROW_HEIGHT);
            DrawUtil.fillRect(ts, row.asFloat(), Rgba.fromRgba8(0x40, 0x50, 0x80, 0xc0));
        }
        if (hasScrollbar) {
            var track = IntRect.fromEdges(box.right() - SCROLLBAR_WIDTH, box.top(), box.right(), box.bot());
            int length = Math.max(6, track.h * rows / this.items.size());
            int offset = (track.h - length) * this.scroll / (this.items.size() - rows);
            var handle = new IntRect(track.x, track.y + offset, track.w, length);
            DrawUtil.fillRect(ts, track.asFloat(), Rgba.fromRgb8(0x30, 0x30, 0x30));
            DrawUtil.fillRect(ts, handle.asFloat(), Rgba.fromRgb8(0xb0, 0xb0, 0xb0));
        }
        DrawUtil.endFill(ts);

        state.begin(ts);
        for (int row = 0; row < rows; row++) {
            Row content = this.getRow(this.scroll + row);
            int y = top + PADDING + row * ROW_HEIGHT;
            drawText(state, content.name, 0, x, y, nameWidth, NAME_COLOR);
            drawText(state, content.detail, 0, x + nameWidth + GAP, y, detailWidth, DETAIL_COLOR);
        }
        state.end();
    }

    /**
     * Cuts the text to the width.
     *
     * @param keepEnd the end of what has to stay visible: if it doesn't fit, the start of the text is cut as well
     */
    public static void drawText(
        TextRendererState state,
        TextLayout text,
        int keepEnd,
        int x,
        int y,
        int maxWidth,
        int color
    ) {
        if (state.measure(text) <= maxWidth) {
            state.drawText(text, x, y, color);
            return;
        }
        String chars = text.text();
        int right = x + maxWidth;
        int dots = state.measure(ELLIPSIS);
        int start = 0;
        if (keepEnd > 0 && state.measureLiteral(chars, 0, keepEnd) > maxWidth - dots) {
            start = state.fitLiteralBefore(chars, keepEnd, maxWidth - dots * 2);
            x += state.drawText(ELLIPSIS, x, y, color).width();
        }
        int end = chars.length();
        if (state.measureLiteral(chars, start, end) > right - x) {
            end = state.fitLiteral(chars, start, right - x - dots);
        }
        if (end > start) {
            x += state.drawText(text, start, end, x, y, color).width();
            if (end < chars.length()) {
                state.drawText(ELLIPSIS, x, y, color);
            }
        }
    }
}
