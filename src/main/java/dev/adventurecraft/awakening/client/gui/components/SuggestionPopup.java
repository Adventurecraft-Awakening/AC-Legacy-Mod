package dev.adventurecraft.awakening.client.gui.components;

import com.mojang.brigadier.suggestion.Suggestion;
import dev.adventurecraft.awakening.chat.ChatFormat;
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
import java.util.stream.IntStream;

/**
 * A list of suggestions above a text box. The keyboard controls it like the one of modern vanilla, and the mouse like
 * that of VS Code: only a click selects.
 */
@Environment(EnvType.CLIENT)
public final class SuggestionPopup {

    private static final int MAX_ROWS = 10;
    private static final int ROW_HEIGHT = 10;
    private static final int PADDING = 2;
    private static final int GAP = 6;
    private static final int SCROLLBAR_WIDTH = 2;
    private static final int PANEL_GAP = 1;
    private static final int SELECTED_COLOR = Rgba.fromRgba8(0x40, 0x50, 0x80, 0xc0);
    private static final int HOVERED_COLOR = Rgba.fromRgba8(0x40, 0x50, 0x80, 0x50);
    /** The color of names that have no color of their own. */
    public static final int NAME_COLOR = Rgba.fromRgb8(0xe0, 0xe0, 0xe0);
    /** The color of text that has no color of its own, in the details and in the result below the box. */
    public static final int DETAIL_COLOR = Rgba.fromRgb8(0xa8, 0xa8, 0xa8);
    public static final int BACKGROUND_COLOR = Rgba.withAlpha(Rgba.BLACK, 224);

    private static final TextLayout ELLIPSIS =
        TextLayout.of(Node.text("...", ChatFormat.GRAY.toStyle()), StyleSchema.DRAWN);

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
    /** Above the list, with what the selected row has no room for. Null if it shows everything. */
    private @Nullable Panel panel;
    /** The line at the top of the panel. */
    private int panelScroll;

    /**
     * @param detail the text beside the name
     * @param count what follows the detail, and stays if that is cut
     * @param overloads what to list in the panel, if there are several
     */
    public record Row(TextLayout name, TextLayout detail, TextLayout count, List<TextLayout> overloads) {

        private static final TextLayout EMPTY = TextLayout.of(Node.EMPTY, StyleSchema.DRAWN);

        public Row(TextLayout name, TextLayout detail) {
            this(name, detail, EMPTY, List.of());
        }
    }

    /** @param textHeight how much of the text is visible */
    private record Panel(IntRect bounds, WrappedText text, int textHeight) {
    }

    public void open(List<? extends Suggestion> items, Function<? super Suggestion, Row> describer) {
        this.items = items;
        this.describer = describer;
        this.rows = new Row[items.size()];
        this.selected = 0;
        this.scroll = 0;
        this.panelScroll = 0;
        this.bounds = IntRect.zero; // The mouse can't be over rows that aren't drawn yet.
        this.panel = null;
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

    private void select(int index) {
        if (this.selected != index) {
            this.selected = index;
            this.panelScroll = 0;
        }
    }

    /** Moves the selection down the list, or up with a negative amount. It goes on at the other end. */
    public void moveSelection(int amount) {
        if (this.isOpen()) {
            this.select(Math.floorMod(this.selected + amount, this.items.size()));
            this.scroll = Math.clamp(this.scroll, this.selected - this.visibleRows + 1, this.selected);
        }
    }

    /**
     * Scrolls the list or the panel down if the mouse is over it, or up with a negative amount. The selection stays.
     *
     * @return whether the mouse is over one of them
     */
    public boolean scroll(IntPoint mouse, int amount) {
        if (this.isOpen() && this.panel != null && this.panel.bounds.contains(mouse)) {
            this.panelScroll += amount; // Drawing it keeps it from going too far.
            return true;
        }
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
        this.select(this.scroll + this.rowAt(mouse));
        return true;
    }

    /** Which of the visible rows is at the height of the mouse. */
    private int rowAt(IntPoint mouse) {
        int top = this.bounds.top() + PADDING / 2;
        return Math.clamp((mouse.y - top) / ROW_HEIGHT, 0, this.visibleRows - 1);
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
        boolean hasScrollbar = rows < this.items.size();
        int barWidth = hasScrollbar ? SCROLLBAR_WIDTH + PADDING : 0;
        int maxWidth = screenWidth - PADDING * 4 - barWidth;
        int nameWidth = 0;
        int detailWidth = 0;
        for (int i = this.scroll; i < this.scroll + rows; i++) {
            Row row = this.getRow(i);
            nameWidth = Math.max(nameWidth, state.measure(row.name));
            detailWidth = Math.max(detailWidth, state.measure(row.detail) + state.measure(row.count));
        }
        nameWidth = Math.min(nameWidth, maxWidth);
        // The panel has the rest of those that are too long for the screen.
        detailWidth = Math.clamp(detailWidth, 0, Math.max(0, maxWidth - nameWidth - GAP));
        int width = detailWidth == 0 ? nameWidth : nameWidth + GAP + detailWidth;
        x = Math.max(PADDING * 2, Math.min(x, screenWidth - PADDING * 2 - width - barWidth));

        int top = bottom - rows * ROW_HEIGHT - PADDING / 2;
        var box = IntRect.fromEdges(x - PADDING, top - PADDING / 2, x + width + PADDING + barWidth, bottom);
        this.bounds = box;

        int selectedRow = this.selected - this.scroll;
        boolean isSelectedVisible = selectedRow >= 0 && selectedRow < rows;
        this.panel = null;
        if (isSelectedVisible) {
            Row row = this.getRow(this.selected);
            boolean hasOverloads = row.overloads.size() > 1;
            if (hasOverloads || state.measure(row.detail) > detailWidth) {
                List<TextLayout> texts = hasOverloads ? row.overloads : List.of(row.detail);
                this.panel = layoutPanel(texts, state, box, screenWidth);
            }
        }

        var ts = Tesselator.instance;
        DrawUtil.beginFill(ts);
        DrawUtil.fillRect(ts, box.asFloat(), BACKGROUND_COLOR);
        var firstRow = new IntRect(box.x, top, box.w - barWidth, ROW_HEIGHT);
        if (isSelectedVisible) {
            DrawUtil.fillRect(ts, firstRow.asFloat().offset(0, selectedRow * ROW_HEIGHT), SELECTED_COLOR);
        }
        if (this.isOver(mouse) && this.rowAt(mouse) != selectedRow) {
            DrawUtil.fillRect(ts, firstRow.asFloat().offset(0, this.rowAt(mouse) * ROW_HEIGHT), HOVERED_COLOR);
        }
        if (this.panel != null) { // Looks like the selected row, as it belongs to that.
            DrawUtil.fillRect(ts, this.panel.bounds.asFloat(), BACKGROUND_COLOR);
            DrawUtil.fillRect(ts, this.panel.bounds.asFloat(), SELECTED_COLOR);
            WrappedText text = this.panel.text;
            int scrolled = text.offsetOf(this.panelScroll);
            fillScrollbar(ts, this.panel.bounds, scrolled, this.panel.textHeight, text.height());
        }
        fillScrollbar(ts, box, this.scroll, rows, this.items.size());
        DrawUtil.endFill(ts);

        state.begin(ts);
        int detailX = x + nameWidth + GAP;
        for (int row = 0; row < rows; row++) {
            Row content = this.getRow(this.scroll + row);
            int y = top + PADDING / 2 + row * ROW_HEIGHT;
            drawText(state, content.name, x, y, nameWidth, NAME_COLOR);

            int cutWidth = Math.max(0, detailWidth - state.measure(content.count));
            drawText(state, content.detail, detailX, y, cutWidth, DETAIL_COLOR);
            int countX = detailX + Math.min(state.measure(content.detail), cutWidth);
            state.drawText(content.count, countX, y, DETAIL_COLOR);
        }
        if (this.panel != null) {
            IntPoint corner = this.panel.bounds.topLeft();
            int height = this.panel.textHeight;
            this.panel.text.draw(
                state, corner.x + PADDING, corner.y + PADDING, this.panelScroll, height, DETAIL_COLOR);
        }
        state.end();
    }

    /** @return null if there is no room above the list */
    private @Nullable Panel layoutPanel(
        List<TextLayout> texts,
        TextRendererState state,
        IntRect list,
        int screenWidth
    ) {
        int barWidth = SCROLLBAR_WIDTH + PADDING;
        // The same numbers as in the hint of a call.
        List<String> labels = texts.size() < 2
            ? List.of()
            : IntStream.rangeClosed(1, texts.size()).mapToObj(Integer::toString).toList();
        var text = new WrappedText(
            labels, texts, state, screenWidth - PADDING * 4 - barWidth, WrappedText.INDENT);
        int textHeight = Math.min(text.height(), list.top() - PANEL_GAP - PADDING);
        if (textHeight < ROW_HEIGHT) {
            return null;
        }
        this.panelScroll = Math.clamp(this.panelScroll, 0, text.findLastPage(textHeight));

        int width = text.width() + PADDING * 2 + (textHeight < text.height() ? barWidth : 0);
        int height = textHeight + PADDING;
        int x = Math.max(PADDING, Math.min(list.left(), screenWidth - PADDING - width));
        return new Panel(new IntRect(x, list.top() - PANEL_GAP - height, width, height), text, textHeight);
    }

    /** Draws a scrollbar on the right side of a box, if not all of its content is visible. */
    private static void fillScrollbar(Tesselator ts, IntRect box, int scroll, int visible, int total) {
        if (visible >= total) {
            return;
        }
        var track = IntRect.fromEdges(box.right() - SCROLLBAR_WIDTH, box.top(), box.right(), box.bot());
        int length = Math.max(6, track.h * visible / total);
        int offset = (track.h - length) * Math.min(scroll, total - visible) / (total - visible);
        var handle = new IntRect(track.x, track.y + offset, track.w, length);
        DrawUtil.fillRect(ts, track.asFloat(), Rgba.fromRgb8(0x30, 0x30, 0x30));
        DrawUtil.fillRect(ts, handle.asFloat(), Rgba.fromRgb8(0xb0, 0xb0, 0xb0));
    }

    /** Cuts the text to the width, and ends it with a gray "..." then. */
    public static void drawText(
        TextRendererState state, TextLayout text, float x, float y, int maxWidth, int color
    ) {
        if (state.measure(text) <= maxWidth) {
            state.drawText(text, x, y, color);
            return;
        }
        String chars = text.text();
        int end = state.fitLiteral(chars, 0, maxWidth - state.measure(ELLIPSIS));
        if (end > 0) {
            x += state.drawText(text, 0, end, x, y, color).width();
            state.drawText(ELLIPSIS, x, y, color);
        }
    }
}
