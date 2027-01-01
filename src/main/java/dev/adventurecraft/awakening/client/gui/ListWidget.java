package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.client.gui.components.IconButton;
import dev.adventurecraft.awakening.common.ScrollableWidget;
import dev.adventurecraft.awakening.extension.client.gui.screen.ExScreen;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.*;
import dev.adventurecraft.awakening.util.DrawUtil;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.locale.I18n;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** A list whose items can be searched, sorted by columns, and picked. */
public class ListWidget<T extends ListItem> extends ScrollableWidget {

    private static final int BAR_HEIGHT = 20;
    private static final int HEADER_HEIGHT = 12;
    private static final int CELL_PADDING = 4;
    private static final int ARROW_WIDTH = 8;
    private static final int MIN_COLUMN_WIDTH = 20;
    /** Columns are left out rather than making the names narrower than this, unless the user does. */
    private static final int MIN_NAME_WIDTH = 100;

    // Kept while the game runs, as screens make a new list each time.
    private static final Map<ListColumn<?>, Integer> draggedWidths = new HashMap<>();
    private static ListColumn<?> sortColumn = ListColumn.NAME;
    private static boolean isDescending;

    private final List<ListColumn<? super T>> columns = new ArrayList<>();
    private List<ListColumn<? super T>> shownColumns = List.of();
    /** Of all but the names, which get the rest. */
    private final Map<ListColumn<? super T>, Integer> columnWidths = new HashMap<>();
    /** The column whose left side is dragged, or 0. */
    private int draggedColumn;

    private final List<T> storageList = new ArrayList<>();
    private final List<T> displayList = new ArrayList<>();
    /** The names of the items that match the search, with the matches colored. */
    private final Map<T, String> matchedNames = new IdentityHashMap<>();

    private final Screen parent;
    private final Map<Button, Runnable> buttons = new HashMap<>();
    private final Map<Button, String> tooltips = new HashMap<>();
    private int nextButtonX;

    private final SearchPatternBox searchPatternBox;
    private Pattern searchPattern;

    private final Supplier<String> pickedValue;
    private final Consumer<String> onPick;

    private int hoveredIndex = -1;

    private IntPoint lastMousePoint = IntPoint.zero;
    private long mouseStillTime = 0L;

    /**
     * The screen keeps what is picked, so that it can also change it without the list.
     *
     * @param columns     those after the name. The last ones are left out if there is no space.
     * @param pickedValue the saved value whose item is highlighted.
     * @param onPick      gets the saved value of each clicked item, also if it is picked already.
     */
    public ListWidget(
        Screen parent,
        IntRect layoutRect,
        int entryHeight,
        List<? extends ListColumn<? super T>> columns,
        Supplier<String> pickedValue,
        Consumer<String> onPick
    ) {
        super(((ExScreen) parent).getMinecraft(), layoutRect, entryHeight);

        this.parent = parent;
        this.nextButtonX = layoutRect.x + 2;
        this.columns.add(ListColumn.NAME);
        this.columns.addAll(columns);
        this.pickedValue = pickedValue;
        this.onPick = onPick;
        this.setLayoutBorder(new IntBorder(0, 0, BAR_HEIGHT + HEADER_HEIGHT, 0));
        this.setLayoutPadding(this.getLayoutPadding().add(new IntBorder(0, this.getScrollbarWidth(), 0, 0)));
        this.searchPatternBox = new SearchPatternBox(parent, createPatternBoxRect(layoutRect), layoutRect);
        this.layoutColumns();
    }

    private static IntRect createPatternBoxRect(IntRect layoutRect) {
        var offset = new IntPoint(2, 0);
        int width = Math.min(layoutRect.width() / 2 - offset.x, 120);
        int x = layoutRect.right() - width - offset.x;
        return new IntRect(x, layoutRect.y + 2, width, 16);
    }

    /**
     * Adds a button to the left side of the bar above the items. The search box gets smaller if it has to.
     *
     * @param icon       one of the constants in {@link IconButton}.
     * @param tooltipKey of the text in the lang file.
     */
    public void addButton(int icon, String tooltipKey, Runnable onClick) {
        IntRect box = this.searchPatternBox.getBoxRect();
        var button = new IconButton(10010 + this.buttons.size(), this.nextButtonX, box.y - 1, 18, icon);
        this.buttons.put(button, onClick);
        this.tooltips.put(button, I18n.getInstance().get(tooltipKey));
        ((List<Button>) this.parent.buttons).add(button);

        this.nextButtonX += button.width + 2;
        int boxLeft = Math.max(box.x, this.nextButtonX + SearchPatternBox.getButtonsWidth(box.h) + 2);
        this.searchPatternBox.setRect(IntRect.fromEdges(boxLeft, box.top(), box.right(), box.bot()));
    }

    @Override
    protected int getEntryCount() {
        return this.getActiveList().size();
    }

    @Override
    protected void entryClicked(int entryIndex, int buttonIndex, boolean doubleClick) {
        T item = this.getActiveList().get(entryIndex);
        if (buttonIndex == 0) {
            this.onPick.accept(item.savedValue());
        }
        else if (buttonIndex == 1) {
            this.itemRightClicked(item);
        }
    }

    protected void itemRightClicked(T item) {
    }

    @Override
    protected void renderContentBackground(Tesselator ts, Rect rect, Point scroll) {
        DrawUtil.fillRect(ts, rect, IntCorner.vertical(0x0f101010, 0xd0101010), null);
    }

    @Override
    protected void beforeEntryRender(Tesselator ts, IntPoint mouseLocation, Point entryLocation) {
        super.beforeEntryRender(ts, mouseLocation, entryLocation);

        this.hoveredIndex = this.getEntryUnderPoint(mouseLocation.asFloat());
    }

    /** Short lists start at the top, below the header. */
    @Override
    protected double getMaxScroll(double totalHeight) {
        return Math.max(super.getMaxScroll(totalHeight), 0);
    }

    private IntRect getHeaderRect() {
        IntRect rect = this.getLayoutRect();
        return new IntRect(rect.x, rect.y + BAR_HEIGHT, rect.w, HEADER_HEIGHT);
    }

    /** Chooses the columns that fit, and their widths. */
    private void layoutColumns() {
        int totalWidth = this.getContentRect().width();
        var widths = new HashMap<ListColumn<? super T>, Integer>();
        int nameWidth = totalWidth;
        for (ListColumn<? super T> column : this.columns) {
            if (column != ListColumn.NAME) {
                int labelWidth = this.client.font.width(column.getLabel()) + ARROW_WIDTH;
                int width = Math.max(labelWidth, this.client.font.width(column.getWidestText())) + CELL_PADDING * 2;
                widths.put(column, width);
                nameWidth -= width;
            }
        }

        int count = this.columns.size();
        while (count > 2 && nameWidth < MIN_NAME_WIDTH) {
            count--;
            nameWidth += widths.remove(this.columns.get(count));
        }
        this.shownColumns = this.columns.subList(0, count);

        this.columnWidths.clear();
        this.columnWidths.putAll(widths);
        this.columnWidths.replaceAll(draggedWidths::getOrDefault);
        if (this.getColumnWidth(0) < MIN_COLUMN_WIDTH) {
            this.columnWidths.putAll(widths); // Dragged in a wider picker.
        }
    }

    private int getColumnWidth(int index) {
        if (index == 0) {
            return this.getContentRect().width() - this.columnWidths.values().stream().mapToInt(w -> w).sum();
        }
        return this.columnWidths.get(this.shownColumns.get(index));
    }

    private int getColumnX(int index) {
        int x = this.getContentRect().x;
        for (int i = 0; i < index; i++) {
            x += this.getColumnWidth(i);
        }
        return x;
    }

    /** Finds the column whose left side is at the point, or returns 0. */
    private int findColumnSide(IntPoint point) {
        if (this.isInHeader(point)) {
            for (int i = 1; i < this.shownColumns.size(); i++) {
                if (Math.abs(point.x - this.getColumnX(i)) <= 3) {
                    return i;
                }
            }
        }
        return 0;
    }

    private boolean isInHeader(IntPoint point) {
        IntRect rect = this.getHeaderRect();
        return rect.containsX(point.x) && point.y >= rect.top() && point.y < rect.bot();
    }

    private int findColumn(int x) {
        int index = this.shownColumns.size() - 1;
        while (index > 0 && x < this.getColumnX(index)) {
            index--;
        }
        return index;
    }

    /** Takes the space from the column on one side and gives it to the other. */
    private void dragColumnSide(int index, int x) {
        int left = this.getColumnX(index - 1);
        int right = this.getColumnX(index) + this.getColumnWidth(index);
        if (right - left < MIN_COLUMN_WIDTH * 2) {
            return;
        }
        x = Math.clamp(x, left + MIN_COLUMN_WIDTH, right - MIN_COLUMN_WIDTH);
        this.setColumnWidth(index, right - x);
        if (index > 1) {
            this.setColumnWidth(index - 1, x - left);
        }
    }

    private void setColumnWidth(int index, int width) {
        ListColumn<? super T> column = this.shownColumns.get(index);
        this.columnWidths.put(column, width);
        draggedWidths.put(column, width);
    }

    /** The items may be sorted by a column that only other lists have. Then it is the name, which is the first. */
    private ListColumn<? super T> getSortColumn() {
        return this.shownColumns.get(Math.max(this.shownColumns.indexOf(sortColumn), 0));
    }

    /** The names start from A if the items were sorted by a column that is not shown here. */
    private boolean isDescending() {
        return isDescending && this.shownColumns.contains(sortColumn);
    }

    private void sortBy(ListColumn<? super T> column) {
        isDescending = column == this.getSortColumn() && !this.isDescending();
        sortColumn = column;
        this.sortItems();
        this.setScroll(Point.zero, false);
    }

    private void sortItems() {
        ListColumn<? super T> column = this.getSortColumn();
        Comparator<T> byName = Comparator.comparing(ListItem::name, String.CASE_INSENSITIVE_ORDER);
        Comparator<T> order = column == ListColumn.NAME ? byName : Comparator.comparingLong(column::getOrder);
        this.storageList.sort((this.isDescending() ? order.reversed() : order).thenComparing(byName));
        this.refresh();
    }

    private void renderHeader(IntPoint mousePoint) {
        IntRect rect = this.getHeaderRect();
        this.fill(rect.left(), rect.top(), rect.right(), rect.bot(), 0xff202020);

        int activeSide = this.draggedColumn != 0 ? this.draggedColumn : this.findColumnSide(mousePoint);
        boolean isHovered = activeSide == 0 && this.isInHeader(mousePoint);
        for (int i = 0; i < this.shownColumns.size(); i++) {
            ListColumn<? super T> column = this.shownColumns.get(i);
            int x = this.getColumnX(i);
            int width = this.getColumnWidth(i);
            if (isHovered && this.findColumn(mousePoint.x) == i) {
                this.fill(x, rect.top(), x + width, rect.bot(), 0xff404040);
            }
            if (i > 0) {
                this.fill(x, rect.top(), x + 1, rect.bot(), activeSide == i ? 0xffffffff : 0xff606060);
            }

            boolean isSorted = column == this.getSortColumn();
            String label = column.getLabel() + (i == 0 ? " §7(" + this.getCountText() + ")" : "");
            int space = width - CELL_PADDING * 2 - (isSorted ? ARROW_WIDTH : 0);
            label = this.cutText(label, space);
            int labelWidth = this.client.font.width(label);
            int labelX = x + CELL_PADDING + (i == 0 ? 0 : space - labelWidth);
            this.client.font.drawShadow(label, labelX, rect.y + 2, Rgba.WHITE);
            if (isSorted) {
                this.renderArrow(labelX + labelWidth + 5, rect.y + 4);
            }
        }
    }

    private void renderArrow(int centerX, int y) {
        for (int row = 0; row < 3; row++) {
            int half = this.isDescending() ? 2 - row : row;
            this.fill(centerX - half, y + row, centerX + half + 1, y + row + 1, 0xffffffff);
        }
    }

    private String getCountText() {
        int total = this.storageList.size();
        return this.searchPattern == null ? "" + total : this.getActiveList().size() + "/" + total;
    }

    /** Cuts text that is wider than the space, without counting its style codes. */
    protected String cutText(String text, int maxWidth) {
        var measurer = (ExTextRenderer) this.client.font;
        if (measurer.measureText(text, 0).width() <= maxWidth) {
            return text;
        }
        int space = Math.max(maxWidth - this.client.font.width("..."), 0);
        int end = measurer.measureText(text, 0, text.length(), space, false).charCount();
        return text.substring(0, end) + "...";
    }

    @Override
    protected void renderEntry(Tesselator ts, int entryIndex, Point entryLocation, int entryHeight) {
        var exText = (ExTextRenderer) this.client.font;
        T item = this.getActiveList().get(entryIndex);
        String displayName = this.matchedNames.getOrDefault(item, item.displayName());

        boolean isPicked = item.savedValue().equals(this.pickedValue.get());
        if (isPicked || this.hoveredIndex == entryIndex) {
            int width = this.getContentRect().width();
            var selectRect = new Rect(entryLocation.x, entryLocation.y, width, entryHeight);

            var borderColor = new IntCorner(isPicked ? 0xff808080 : 0x80808080);
            var backColor = new IntCorner(isPicked ? 0xff000000 : 0x80000000);

            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            ts.begin();
            this.renderContentSelection(ts, selectRect, new Border(1), borderColor, backColor, null, null);
            ts.end();
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_BLEND);
        }

        float y = (float) entryLocation.y + 4;
        int nameWidth = this.getColumnWidth(0) - CELL_PADDING * 2;
        exText.drawString(this.cutText(displayName, nameWidth), this.getColumnX(0) + CELL_PADDING, y, Rgba.WHITE, true);

        for (int i = 1; i < this.shownColumns.size(); i++) {
            int width = this.getColumnWidth(i);
            String text = this.cutText(this.shownColumns.get(i).getText(item), width - CELL_PADDING * 2);
            int textX = this.getColumnX(i) + width - CELL_PADDING - this.client.font.width(text);
            exText.drawString(text, textX, y, 0xffb0b0b0, true);
        }
    }

    public void charTyped(char codepoint, int key) {
        this.searchPatternBox.charTyped(codepoint, key);
    }

    public void clicked(IntPoint mouseLocation, int buttonIndex) {
        this.searchPatternBox.clicked(mouseLocation, buttonIndex);

        if (buttonIndex == 0 && this.isInHeader(mouseLocation)) {
            this.draggedColumn = this.findColumnSide(mouseLocation);
            if (this.draggedColumn == 0) {
                this.sortBy(this.shownColumns.get(this.findColumn(mouseLocation.x)));
            }
        }
    }

    public @Override boolean buttonClicked(Button button) {
        if (this.searchPatternBox.buttonClicked(button)) {
            return true;
        }
        Runnable onClick = this.buttons.get(button);
        if (onClick != null) {
            onClick.run();
            return true;
        }
        return super.buttonClicked(button);
    }

    public boolean isSearching() {
        return this.searchPatternBox.isActive();
    }

    /** Shows these items instead. */
    public void setItems(List<T> items) {
        this.storageList.clear();
        this.storageList.addAll(items);
        this.sortItems();
    }

    public void refresh() {
        this.matchedNames.clear();
        this.displayList.clear();

        if (this.searchPattern != null) {
            this.applySearchPattern(this.searchPattern);
        }
    }

    private void applySearchPattern(Pattern pattern) {
        final var matcher = pattern.matcher("");
        final var builder = new StringBuilder();

        this.storageList.stream().filter(item -> {
            builder.setLength(0);
            return this.matchItem(item, matcher, builder);
        }).collect(Collectors.toCollection(() -> this.displayList));
    }

    private boolean matchItem(T item, Matcher matcher, StringBuilder builder) {
        final String matchStyle = "§3";
        final String resetStyle = "§r";

        // TODO: colorize name before match styling?

        final String name = item.name();
        matcher.reset(name);

        int last = 0;
        while (matcher.find()) {
            int start = matcher.start();
            int end = matcher.end();
            builder.append(name, last, start); // append unmatched text ahead of match

            builder.append(matchStyle); // push style
            builder.append(name, start, end); // append matched text
            builder.append(resetStyle); // pop style
            last = end;
        }

        if (last == 0) {
            return false;
        }
        builder.append(name, last, name.length()); // append remaining unmatched text

        this.matchedNames.put(item, builder.toString());
        return true;
    }

    public void tick() {
        this.searchPatternBox.tick();

        Pattern nextPattern = this.searchPatternBox.getPattern();
        if (this.searchPattern != nextPattern) {
            this.searchPattern = nextPattern;

            this.refresh();
        }
    }

    public @Override void render(IntPoint mouseLocation, float tickTime) {
        if (!Mouse.isButtonDown(0)) {
            this.draggedColumn = 0;
        }
        if (this.draggedColumn != 0) {
            this.dragColumnSide(this.draggedColumn, mouseLocation.x);
        }
        super.render(mouseLocation, tickTime);

        this.renderHeader(mouseLocation);
        this.searchPatternBox.render();

        this.renderHoverTooltipUnderMouse(mouseLocation);
    }

    /** The screen draws the buttons, so this has to come after them. */
    public void renderButtonTooltip(IntPoint mousePoint) {
        for (Button button : (List<Button>) this.parent.buttons) {
            String text = this.tooltips.getOrDefault(button, this.searchPatternBox.getTooltip(button));
            if (text != null && button.isMouseOver(this.client, mousePoint.x, mousePoint.y)) {
                int width = this.client.font.width(text) + 8;
                int x = Math.min(mousePoint.x + 8, this.getLayoutRect().right() - width);
                int y = mousePoint.y + 12;
                this.fill(x, y, x + width, y + 14, 0xe0000000);
                this.client.font.drawShadow(text, x + 4, y + 3, Rgba.WHITE);
            }
        }
    }

    private void renderHoverTooltipUnderMouse(IntPoint mousePoint) {
        IntPoint mouseDelta = mousePoint.sub(this.lastMousePoint).abs();
        if (mouseDelta.x > 5 || mouseDelta.y > 5) {
            this.lastMousePoint = mousePoint;
            this.mouseStillTime = System.currentTimeMillis();
            return;
        }

        int hoverDelay = 500;
        if (System.currentTimeMillis() >= this.mouseStillTime + hoverDelay) {
            int hoverIndex = getHoveredIndex();
            if (hoverIndex != -1) {
                this.lastMousePoint = mousePoint;
                this.renderItemTooltip(this.getActiveList().get(hoverIndex), mousePoint);
            }
        }
    }

    public void renderItemTooltip(T item, IntPoint mousePoint) {
    }

    public int getHoveredIndex() {
        return this.hoveredIndex;
    }

    private boolean canUseStorageList() {
        return this.displayList.isEmpty() && this.searchPattern == null;
    }

    public List<T> getActiveList() {
        if (this.canUseStorageList()) {
            return this.storageList;
        }
        return this.displayList;
    }

    public List<T> getStorageList() {
        return this.storageList;
    }

    public List<T> getDisplayList() {
        return this.displayList;
    }
}
