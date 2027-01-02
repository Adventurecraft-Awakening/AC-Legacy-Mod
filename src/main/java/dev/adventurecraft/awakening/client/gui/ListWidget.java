package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.chat.ChatFormat;
import dev.adventurecraft.awakening.client.gui.components.IconButton;
import dev.adventurecraft.awakening.common.ScrollableWidget;
import dev.adventurecraft.awakening.common.TextRendererState;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleRule;
import dev.adventurecraft.awakening.extension.client.gui.screen.ExScreen;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.*;
import dev.adventurecraft.awakening.text.LayoutFormatter;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.util.DrawUtil;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Tesselator;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** A list whose items can be searched, sorted by columns, and picked. */
public abstract class ListWidget<T extends ListItem> extends ScrollableWidget {

    private static final int BAR_HEIGHT = 20;
    private static final int HEADER_HEIGHT = 12;
    private static final int CELL_PADDING = 4;
    private static final int ARROW_WIDTH = 8;
    private static final StyleRule COUNT_STYLE = ChatFormat.GRAY.toStyle();
    private static final StyleRule MATCH_STYLE =
        StyleRule.of(Style.UNDERLINED, true).with(Style.UNDERLINE_COLOR, ChatFormat.DARK_AQUA.color());
    private static final int MIN_COLUMN_WIDTH = 20;
    /** Columns are left out rather than making the names narrower than this, unless the user does. */
    private static final int MIN_NAME_WIDTH = 100;

    // Kept while the game runs, as screens make a new list each time.
    private static final Map<ListColumn<?>, Integer> draggedWidths = new HashMap<>();
    private static ListColumn<?> lastSortColumn = ListColumn.NAME;
    private static boolean wasDescending;

    private final List<ListColumn<? super T>> columns = new ArrayList<>();
    private List<ListColumn<? super T>> shownColumns = List.of();
    /** Of all but the names, which get the rest. */
    private final Map<ListColumn<? super T>, Integer> columnWidths = new HashMap<>();
    /** The column whose left side is dragged, or 0. */
    private int draggedColumn;
    private ListColumn<? super T> sortColumn;
    private boolean isDescending;

    private final List<T> storageList = new ArrayList<>();
    private final List<T> displayList = new ArrayList<>();
    /** The names of the items that match the search, with the matches underlined. */
    private final Map<T, TextLayout> matchedNames = new IdentityHashMap<>();

    private final Screen parent;
    private int nextButtonX;

    private final SearchPatternBox searchPatternBox;
    private Pattern searchPattern;

    private final List<String> pickedKeys = new ArrayList<>();

    private int hoveredIndex = -1;

    private IntPoint lastMousePoint = IntPoint.zero;
    private long mouseStillTime = 0L;

    /** @param columns those after the name. The last ones are left out if there is no space. */
    public ListWidget(
        Screen parent,
        IntRect layoutRect,
        int entryHeight,
        List<? extends ListColumn<? super T>> columns
    ) {
        super(((ExScreen) parent).getMinecraft(), layoutRect, entryHeight);

        this.parent = parent;
        this.nextButtonX = layoutRect.x + 2;
        this.columns.add(ListColumn.NAME);
        this.columns.addAll(columns);
        this.setLayoutBorder(new IntBorder(0, 0, BAR_HEIGHT + HEADER_HEIGHT, 0));
        this.setLayoutPadding(this.getLayoutPadding().add(new IntBorder(0, this.getScrollbarWidth(), 0, 0)));
        this.searchPatternBox = new SearchPatternBox(parent, createPatternBoxRect(layoutRect), layoutRect);
        this.layoutColumns();
        // The last one may be a column that only other lists have. Then it is the name, which is the first.
        this.sortColumn = this.shownColumns.get(Math.max(this.shownColumns.indexOf(lastSortColumn), 0));
        this.isDescending = wasDescending && this.sortColumn == lastSortColumn;
    }

    /** Called after a click picked items, also if they were picked already, but not when the screen changes the keys. */
    protected abstract void onPicked();

    /** Whether a click with Ctrl or Cmd adds or removes an item, instead of picking only that. */
    protected boolean canPickSeveral() {
        return false;
    }

    /** The keys of the highlighted items, in the order in which they were picked. */
    public List<String> getPickedKeys() {
        return Collections.unmodifiableList(this.pickedKeys);
    }

    /** The key that was picked last, or an empty text for none. */
    public String getPickedKey() {
        return this.pickedKeys.isEmpty() ? "" : this.pickedKeys.getLast();
    }

    /** Picks only this, or nothing if it is empty. */
    public void setPickedKey(String key) {
        this.pickedKeys.clear();
        if (!key.isEmpty()) {
            this.pickedKeys.add(key);
        }
    }

    public void addPickedKey(String key) {
        if (!this.pickedKeys.contains(key)) {
            this.pickedKeys.add(key);
        }
    }

    public void removePickedKey(String key) {
        this.pickedKeys.remove(key);
    }

    /** For a button that picks nothing. */
    public void pickNone() {
        this.pickedKeys.clear();
        this.onPicked();
    }

    private static IntRect createPatternBoxRect(IntRect layoutRect) {
        var offset = new IntPoint(2, 0);
        int width = Math.min(layoutRect.width() / 2 - offset.x, 120);
        int x = layoutRect.right() - width - offset.x;
        return new IntRect(x, layoutRect.y + 2, width, 16);
    }

    /**
     * Adds a button to the left side of the bar above the items. The search box gets smaller if it has to.
     * Clicks on it go to {@link #buttonClicked}, like those on all buttons of the screen.
     *
     * @param icon       one of the constants in {@link IconButton}.
     * @param tooltipKey of the text in the lang file.
     */
    public Button addButton(int icon, String tooltipKey) {
        IntRect box = this.searchPatternBox.getBoxRect();
        var button = new IconButton(10010, this.nextButtonX, box.y - 1, 18, icon, tooltipKey);
        ((List<Button>) this.parent.buttons).add(button);

        this.nextButtonX += button.width + 2;
        int boxLeft = Math.max(box.x, this.nextButtonX + SearchPatternBox.getButtonsWidth(box.h) + 2);
        this.searchPatternBox.setRect(IntRect.fromEdges(boxLeft, box.top(), box.right(), box.bot()));
        return button;
    }

    @Override
    protected int getEntryCount() {
        return this.getActiveList().size();
    }

    @Override
    protected void entryClicked(int entryIndex, int buttonIndex, boolean doubleClick) {
        T item = this.getActiveList().get(entryIndex);
        if (buttonIndex == 0) {
            if (!this.canPickSeveral() || !isCtrlDown()) {
                this.setPickedKey(item.key());
            }
            else if (this.pickedKeys.contains(item.key())) {
                this.removePickedKey(item.key());
            }
            else {
                this.addPickedKey(item.key());
            }
            this.onPicked();
        }
        else if (buttonIndex == 1) {
            this.itemRightClicked(item);
        }
    }

    private static boolean isCtrlDown() {
        return Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL)
            || Keyboard.isKeyDown(Keyboard.KEY_LMETA) || Keyboard.isKeyDown(Keyboard.KEY_RMETA);
    }

    protected void itemRightClicked(T item) {
    }

    @Override
    protected void renderContentBackground(Tesselator ts, Rect rect, Point scroll) {
        DrawUtil.beginFill(ts);
        DrawUtil.fillRect(ts, rect, IntCorner.vertical(0x0f101010, 0xd0101010), null);
        DrawUtil.endFill(ts);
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

    /** Lists that are made later start with this order too, but those on the screen keep their own. */
    private void sortBy(ListColumn<? super T> column) {
        this.isDescending = column == this.sortColumn && !this.isDescending;
        this.sortColumn = column;
        wasDescending = this.isDescending;
        lastSortColumn = column;
        this.sortItems();
        this.setScroll(Point.zero, false);
    }

    private void sortItems() {
        ListColumn<? super T> column = this.sortColumn;
        Comparator<T> byName = Comparator.comparing(ListItem::name, String.CASE_INSENSITIVE_ORDER);
        Comparator<T> order = column == ListColumn.NAME ? byName : Comparator.comparingLong(column::getOrder);
        this.storageList.sort((this.isDescending ? order.reversed() : order).thenComparing(byName));
        this.refresh();
    }

    private void renderHeader(IntPoint mousePoint) {
        IntRect rect = this.getHeaderRect();
        this.fill(rect.left(), rect.top(), rect.right(), rect.bot(), 0xff202020);

        int activeSide = this.draggedColumn != 0 ? this.draggedColumn : this.findColumnSide(mousePoint);
        boolean isHovered = activeSide == 0 && this.isInHeader(mousePoint);
        TextRendererState state = this.createTextState();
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

            boolean isSorted = column == this.sortColumn;
            var label = new LayoutFormatter(StyleSchema.DRAWN);
            label.write(column.getLabel());
            if (i == 0) {
                label.write(" (" + this.getCountText() + ")", COUNT_STYLE);
            }
            int space = width - CELL_PADDING * 2 - (isSorted ? ARROW_WIDTH : 0);
            state.begin(Tesselator.instance);
            int labelWidth = drawCell(state, label.build(), x + CELL_PADDING, rect.y + 2, space, i != 0, Rgba.WHITE);
            state.end();
            int labelX = x + CELL_PADDING + (i == 0 ? 0 : space - labelWidth);
            if (isSorted) {
                this.renderArrow(labelX + labelWidth + 5, rect.y + 4);
            }
        }
    }

    private void renderArrow(int centerX, int y) {
        for (int row = 0; row < 3; row++) {
            int half = this.isDescending ? 2 - row : row;
            this.fill(centerX - half, y + row, centerX + half + 1, y + row + 1, 0xffffffff);
        }
    }

    private String getCountText() {
        int total = this.storageList.size();
        return this.searchPattern == null ? "" + total : this.getActiveList().size() + "/" + total;
    }

    private TextRendererState createTextState() {
        TextRendererState state = ((ExTextRenderer) this.client.font).createState();
        state.setShadowOffset(1, 1);
        return state;
    }

    /**
     * Cuts the text if it is wider than the space.
     *
     * @return the width of the text that is drawn
     */
    private static int drawCell(
        TextRendererState state, TextLayout text, int x, float y, int space, boolean alignRight, int color
    ) {
        text = state.cut(text, space);
        int width = state.measure(text);
        state.drawText(text, alignRight ? x + space - width : x, y, color);
        return width;
    }

    @Override
    protected void renderEntry(Tesselator ts, int entryIndex, Point entryLocation, int entryHeight) {
        T item = this.getActiveList().get(entryIndex);

        boolean isPicked = this.pickedKeys.contains(item.key());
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
        TextRendererState state = this.createTextState();
        state.begin(ts);
        for (int i = 0; i < this.shownColumns.size(); i++) {
            boolean isName = i == 0;
            TextLayout text = isName
                ? this.matchedNames.getOrDefault(item, item.displayName())
                : TextLayout.of(Node.text(this.shownColumns.get(i).getText(item)), StyleSchema.DRAWN);
            int space = this.getColumnWidth(i) - CELL_PADDING * 2;
            int color = isName ? Rgba.WHITE : 0xffb0b0b0;
            drawCell(state, text, this.getColumnX(i) + CELL_PADDING, y, space, !isName, color);
        }
        state.end();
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

        this.storageList.stream()
            .filter(item -> this.matchItem(item, matcher))
            .collect(Collectors.toCollection(() -> this.displayList));
    }

    private boolean matchItem(T item, Matcher matcher) {
        TextLayout name = item.displayName();
        matcher.reset(item.name());

        var out = new LayoutFormatter(StyleSchema.DRAWN);
        int last = 0;
        while (matcher.find()) {
            name.part(last, matcher.start()).display(out);
            out.display(name.part(matcher.start(), matcher.end()), MATCH_STYLE);
            last = matcher.end();
        }

        if (last == 0) {
            return false;
        }
        name.part(last, name.text().length()).display(out);

        this.matchedNames.put(item, out.build());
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
    }

    /** Has to come after all lists of the screen, as they would cover it. */
    public void renderHoverTooltipUnderMouse(IntPoint mousePoint) {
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
