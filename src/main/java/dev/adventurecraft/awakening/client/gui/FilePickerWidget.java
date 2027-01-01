package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.client.gui.components.IconButton;
import dev.adventurecraft.awakening.common.ScrollableWidget;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.ExTextureManager;
import dev.adventurecraft.awakening.extension.client.gui.screen.ExScreen;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.filesystem.FileIconFlags;
import dev.adventurecraft.awakening.filesystem.FileIconOptions;
import dev.adventurecraft.awakening.filesystem.FileIconRenderer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.*;
import dev.adventurecraft.awakening.text.LineBreaker;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.util.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.locale.I18n;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class FilePickerWidget extends ScrollableWidget {

    private static final int BAR_HEIGHT = 20;
    private static final int HEADER_HEIGHT = 12;
    private static final int CELL_PADDING = 4;
    private static final int ARROW_WIDTH = 8;
    private static final int MIN_COLUMN_WIDTH = 20;
    /** Columns are left out rather than making the names narrower than this, unless the user does. */
    private static final int MIN_NAME_WIDTH = 100;

    // Kept while the game runs, as screens make a new picker each time.
    private static final Map<FileColumn, Integer> draggedWidths = new EnumMap<>(FileColumn.class);
    private static FileColumn sortColumn = FileColumn.NAME;
    private static boolean isDescending;

    private final List<FileColumn> columns;
    private List<FileColumn> shownColumns = List.of();
    /** Of all but the names, which get the rest. */
    private final Map<FileColumn, Integer> columnWidths = new EnumMap<>(FileColumn.class);
    /** The column whose left side is dragged, or 0. */
    private int draggedColumn;

    private final List<Entry> storageList = new ArrayList<>();
    private final List<Entry> displayList = new ArrayList<>();

    private final Screen parent;
    private final Map<Button, Runnable> buttons = new HashMap<>();
    private final Map<Button, String> tooltips = new HashMap<>();
    private int nextButtonX;

    private final SearchPatternBox searchPatternBox;
    private Pattern searchPattern;

    private final Function<Path, String> toValue;
    private final Supplier<String> pickedValue;
    private final Consumer<String> onPick;

    private int hoveredIndex = -1;

    private IntPoint lastMousePoint = IntPoint.zero;
    private long mouseStillTime = 0L;

    /**
     * The screen keeps what is picked, so that it can also change it without the picker.
     *
     * @param columns     begins with the name. The last ones are left out if there is no space.
     * @param toValue     what the screen saves for a file, such as its name.
     * @param pickedValue the value whose file is highlighted.
     * @param onPick      gets the value of each clicked file, also if it is picked already.
     */
    public FilePickerWidget(
        Screen parent,
        IntRect layoutRect,
        int entryHeight,
        List<FileColumn> columns,
        Function<Path, String> toValue,
        Supplier<String> pickedValue,
        Consumer<String> onPick
    ) {
        super(((ExScreen) parent).getMinecraft(), layoutRect, entryHeight);

        this.parent = parent;
        this.nextButtonX = layoutRect.x + 2;
        this.columns = columns;
        this.toValue = toValue;
        this.pickedValue = pickedValue;
        this.onPick = onPick;
        this.setLayoutBorder(new IntBorder(0, 0, BAR_HEIGHT + HEADER_HEIGHT, 0));
        this.setLayoutPadding(this.getLayoutPadding().add(new IntBorder(0, this.getScrollbarWidth(), 0, 0)));
        this.searchPatternBox = new SearchPatternBox(parent, createPatternBoxRect(layoutRect), layoutRect.x);
        this.layoutColumns();
    }

    private static IntRect createPatternBoxRect(IntRect layoutRect) {
        var offset = new IntPoint(2, 0);
        int width = Math.min(layoutRect.width() / 2 - offset.x, 120);
        int x = layoutRect.right() - width - offset.x;
        return new IntRect(x, layoutRect.y + 2, width, 16);
    }

    /**
     * Adds a button to the left side of the bar above the files. The search box gets smaller if it has to.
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
        Entry entry = this.getActiveList().get(entryIndex);
        if (buttonIndex == 0) {
            this.onPick.accept(entry.savedValue());
        }
        else if (buttonIndex == 1) {
            if (entry.file() == null) {
                return;
            }
            try {
                DesktopUtil.browseFileDirectory(entry.file());
            }
            catch (Exception ex) {
                ACMod.LOGGER.warn("Failed to browse file dir: ", ex);
            }
        }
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
        var widths = new EnumMap<FileColumn, Integer>(FileColumn.class);
        int nameWidth = totalWidth;
        List<FileColumn> columns = this.columns.stream().filter(column -> !column.isOnlyInTooltip()).toList();
        for (FileColumn column : columns) {
            if (column != FileColumn.NAME) {
                int labelWidth = this.client.font.width(column.getLabel()) + ARROW_WIDTH;
                int width = Math.max(labelWidth, this.client.font.width(column.getWidestText())) + CELL_PADDING * 2;
                widths.put(column, width);
                nameWidth -= width;
            }
        }

        int count = columns.size();
        while (count > 2 && nameWidth < MIN_NAME_WIDTH) {
            count--;
            nameWidth += widths.remove(columns.get(count));
        }
        this.shownColumns = columns.subList(0, count);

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
        FileColumn column = this.shownColumns.get(index);
        this.columnWidths.put(column, width);
        draggedWidths.put(column, width);
    }

    /** The files may be sorted by a column that other screens have. */
    private FileColumn getSortColumn() {
        return this.shownColumns.contains(sortColumn) ? sortColumn : FileColumn.NAME;
    }

    /** The names start from A if the files were sorted by a column that is not shown here. */
    private boolean isDescending() {
        return isDescending && this.shownColumns.contains(sortColumn);
    }

    private void sortBy(FileColumn column) {
        isDescending = column == this.getSortColumn() && !this.isDescending();
        sortColumn = column;
        this.sortFiles();
        this.setScroll(Point.zero, false);
    }

    private void sortFiles() {
        FileColumn column = this.getSortColumn();
        Comparator<Entry> byName = Comparator.comparing(
            entry -> entry.getText(FileColumn.NAME), String.CASE_INSENSITIVE_ORDER);
        Comparator<Entry> order = column == FileColumn.NAME
            ? byName
            : Comparator.comparingLong(entry -> entry.getOrder(column));
        this.storageList.sort((this.isDescending() ? order.reversed() : order).thenComparing(byName));
        this.refresh();
    }

    private void renderHeader(IntPoint mousePoint) {
        IntRect rect = this.getHeaderRect();
        this.fill(rect.left(), rect.top(), rect.right(), rect.bot(), 0xff202020);

        int activeSide = this.draggedColumn != 0 ? this.draggedColumn : this.findColumnSide(mousePoint);
        boolean isHovered = activeSide == 0 && this.isInHeader(mousePoint);
        for (int i = 0; i < this.shownColumns.size(); i++) {
            FileColumn column = this.shownColumns.get(i);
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
    private String cutText(String text, int maxWidth) {
        var measurer = (ExTextRenderer) this.client.font;
        if (measurer.measureText(text, 0).width() <= maxWidth) {
            return text;
        }
        int space = Math.max(maxWidth - this.client.font.width("..."), 0);
        int end = measurer.measureText(text, 0, text.length(), space, false).charCount();
        return text.substring(0, end) + "...";
    }

    /** Breaks text that is wider than the space into lines. Styles end with their line. */
    private List<String> wrapText(String text, int maxWidth) {
        var layout = TextLayout.of(Node.text(text), StyleSchema.DRAWN);
        return LineBreaker.splitPath(layout, (ExTextRenderer) this.client.font, maxWidth)
            .stream()
            .map(line -> text.substring(line.start(), line.end()))
            .toList();
    }

    @Override
    protected void renderEntry(Tesselator ts, int entryIndex, Point entryLocation, int entryHeight) {
        var exText = (ExTextRenderer) this.client.font;
        Entry entry = this.getActiveList().get(entryIndex);
        String displayName = entry.getDisplayName();

        boolean isPicked = entry.savedValue().equals(this.pickedValue.get());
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
            String text = this.cutText(entry.getText(this.shownColumns.get(i)), width - CELL_PADDING * 2);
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

    /** Shows these files instead. */
    public void setFiles(List<Path> files) {
        this.setEntries(files.stream().map(file -> new Entry(file, this.toValue.apply(file))).toList());
    }

    /**
     * Shows names of something other than files. Each is its own value.
     *
     * @param colorize adds style codes to a name.
     */
    public void setNames(List<String> names, UnaryOperator<String> colorize) {
        this.setEntries(names.stream().map(name -> new Entry(name, colorize)).toList());
    }

    private void setEntries(List<Entry> entries) {
        this.storageList.clear();
        this.storageList.addAll(entries);
        this.sortFiles();
    }

    public void refresh() {
        for (Entry entry : this.displayList) {
            entry.setDisplayName(null);
        }
        this.displayList.clear();

        if (this.searchPattern != null) {
            this.applySearchPattern(this.searchPattern);
        }
    }

    private void applySearchPattern(Pattern pattern) {
        final var matcher = pattern.matcher("");
        final var builder = new StringBuilder();

        this.storageList.stream().filter(entry -> {
            builder.setLength(0);
            return matchEntry(entry, matcher, builder);
        }).collect(Collectors.toCollection(() -> this.displayList));
    }

    private static boolean matchEntry(Entry entry, Matcher matcher, StringBuilder builder) {
        final String matchStyle = "§3";
        final String resetStyle = "§r";

        // TODO: colorize path before match styling?

        final String fileName = entry.getName();
        matcher.reset(fileName);

        int last = 0;
        while (matcher.find()) {
            int start = matcher.start();
            int end = matcher.end();
            builder.append(fileName, last, start); // append unmatched text ahead of match

            builder.append(matchStyle); // push style
            builder.append(fileName, start, end); // append matched text
            builder.append(resetStyle); // pop style
            last = end;
        }

        if (last == 0) {
            return false;
        }
        builder.append(fileName, last, fileName.length()); // append remaining unmatched text

        entry.setDisplayName(builder.toString());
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
                this.renderHoverTooltip(hoverIndex, mousePoint);
            }
        }
    }

    public void renderHoverTooltip(int entryIndex, IntPoint mousePoint) {
        Entry entry = this.getActiveList().get(entryIndex);
        Path path = entry.file();
        if (path == null) {
            return;
        }

        IntRect layoutRect = this.getLayoutRect();
        int textWidth = layoutRect.width() - 10;
        boolean isDetailed = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT);
        List<List<String>> items = new ArrayList<>();
        for (FileColumn column : this.columns) {
            var cell = entry.getCell(column);
            if (cell != null) {
                String text = column == FileColumn.NAME
                    ? FileDisplayUtil.colorizePath(path.getFileName())
                    : column.describe(cell);
                String line = "§7" + column.getLabel() + ": §r" + text;
                // Names and titles can be long.
                items.add(isDetailed ? this.wrapText(line, textWidth) : List.of(this.cutText(line, textWidth)));
            }
        }

        if (isDetailed) {
            String line = "§7Dir: §r" + FileDisplayUtil.colorizePath(path.getParent().normalize());
            items.add(this.wrapText(line, textWidth));
        }

        int maxWidth = items.stream().flatMap(List::stream).mapToInt(line -> this.client.font.width(line)).max().orElse(0);
        if (maxWidth == 0) {
            return;
        }

        int lineCount = items.stream().mapToInt(List::size).sum();
        int height = 11 * lineCount + 4 * (items.size() - 1) + 6;
        int x = layoutRect.left(); // Not centered, as it would jump around between files.
        int y = Math.min(mousePoint.y + 4, layoutRect.bot() - height);

        int xEnd = x + maxWidth + 10;
        int yEnd = y + height;

        fillGradient(x, y, xEnd, yEnd, 0xe0000000, 0xe0000000);

        var renderer = FileIconRenderer.getShared();
        if (renderer != null) {
            double size = 32; // scaling test: (Math.sin(System.currentTimeMillis() / 4000.0) + 1.0) * 31 + 1;
            this.renderFileIcon(renderer, path, new Rect(x - 32, y, size, size));
        }

        int lineY = y + 5;
        for (List<String> lines : items) {
            for (String line : lines) {
                this.client.font.drawShadow(line, x + 5, lineY, 14540253);
                lineY += 11;
            }
            lineY += 4;
        }
    }

    private void renderFileIcon(FileIconRenderer renderer, Path path, Rect rect) {
        Rect realRect = GLUtil.projectModelViewProj(rect);
        int realWidth = (int) Math.round(realRect.width());
        int realHeight = (int) Math.round(realRect.height());

        var flags = List.of(FileIconFlags.Icon, FileIconFlags.Symbolic);
        var options = new FileIconOptions(ImageFormat.RGBA_U8, realWidth, realHeight, 1, flags);
        var iconImage = renderer.getIcon(path, options);
        if (iconImage == null) {
            return;
        }

        var ts = Tesselator.instance;
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);

        var texMan = (ExTextureManager) this.client.textures;
        int texId = texMan.loadTexture(iconImage);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);

        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);

        ts.begin();
        DrawUtil.fillRect(ts, rect, new IntCorner(Rgba.WHITE), new Rect(0, 0, 1, 1));
        ts.end();

        texMan.releaseTexture(texId);
    }

    public int getHoveredIndex() {
        return this.hoveredIndex;
    }

    private boolean canUseStorageList() {
        return this.displayList.isEmpty() && this.searchPattern == null;
    }

    public List<Entry> getActiveList() {
        if (this.canUseStorageList()) {
            return this.storageList;
        }
        return this.displayList;
    }

    public List<Entry> getStorageList() {
        return this.storageList;
    }

    public List<Entry> getDisplayList() {
        return this.displayList;
    }

    /** A file, or only a name. */
    public static class Entry {
        private final @Nullable Path file;
        private final String name;
        private final String savedValue;
        private final @Nullable UnaryOperator<String> colorize;
        private final Map<FileColumn, FileColumn.Cell> cells = new EnumMap<>(FileColumn.class);
        private String displayName;

        public Entry(Path file, String savedValue) {
            this.file = file;
            this.name = file.getFileName().toString();
            this.savedValue = savedValue;
            this.colorize = null;
        }

        public Entry(String name, UnaryOperator<String> colorize) {
            this.file = null;
            this.name = name;
            this.savedValue = name;
            this.colorize = colorize;
        }

        public String getName() {
            return this.name;
        }

        /** Reads the file the first time, so only ask for files that are visible or need sorting. */
        public @Nullable FileColumn.Cell getCell(FileColumn column) {
            if (!this.cells.containsKey(column)) {
                this.cells.put(column, this.readCell(column));
            }
            return this.cells.get(column);
        }

        private @Nullable FileColumn.Cell readCell(FileColumn column) {
            if (this.file == null) {
                return column == FileColumn.NAME ? new FileColumn.Cell(this.name, 0) : null;
            }
            try {
                return column.read(this.file);
            }
            catch (IOException ex) {
                // The file can still be picked, its cell stays empty.
                ACMod.LOGGER.warn("Failed to read {} of \"{}\".", column, this.file, ex);
                return null;
            }
        }

        public String getText(FileColumn column) {
            var cell = this.getCell(column);
            return cell == null ? "" : cell.text();
        }

        /** Files without a value come first. */
        public long getOrder(FileColumn column) {
            var cell = this.getCell(column);
            return cell == null ? Long.MIN_VALUE : cell.order();
        }

        public @Nullable Path file() {
            return this.file;
        }

        /** What the screen saves when this entry is picked. */
        public String savedValue() {
            return this.savedValue;
        }

        public String getDisplayName() {
            if (this.displayName == null) {
                this.displayName = this.file == null
                    ? this.colorize.apply(this.name)
                    : FileDisplayUtil.colorizePath(this.file.getFileName());
            }
            return this.displayName;
        }

        public void setDisplayName(String value) {
            this.displayName = value;
        }
    }
}