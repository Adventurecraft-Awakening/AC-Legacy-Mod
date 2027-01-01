package dev.adventurecraft.awakening.client.gui.components;

import dev.adventurecraft.awakening.chat.LegacyFormatter;
import dev.adventurecraft.awakening.client.gui.EditSelection;
import dev.adventurecraft.awakening.client.gui.TextInputArea;
import dev.adventurecraft.awakening.common.ClipboardHandler;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.IntBorder;
import dev.adventurecraft.awakening.layout.IntPoint;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextInput;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.util.DrawUtil;
import dev.adventurecraft.awakening.util.MathF;
import dev.adventurecraft.awakening.util.ReverseMatcher;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntArrays;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.renderer.Tesselator;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.input.Keyboard;

import java.util.function.Function;
import java.util.regex.Pattern;

@Environment(EnvType.CLIENT)
public class AC_EditBox extends GuiComponent {

    private static final Pattern BOUNDARY_PATTERN = Pattern.compile("\\W\\w", Pattern.MULTILINE);

    private IntRect rect;
    private StringBuilder value;
    private int maxLength;
    /** The caret and selection. Kept while the box is inactive, so that focusing it again resumes where it left off. */
    private @Nullable EditSelection selection;
    private boolean active;

    private int version;
    private int renderVersion;

    /** See {@link #lineStarts()}. */
    private final IntArrayList lineStarts = new IntArrayList();
    private int linesVersion = -1;

    private int tickCount;
    private boolean visible = true;

    private int activeTextColor;
    private int inactiveTextColor;
    private int boxBackColor;
    private int boxBorderColor;

    private Function<String, TextLayout> highlighter = AC_EditBox::colorCodes;
    /** The value as it was last drawn. */
    private TextLayout coloredValue;

    public AC_EditBox(IntRect rect, String value) {
        this.rect = rect;
        this.maxLength = Integer.MAX_VALUE;
        this.value = new StringBuilder(value);
        this.coloredValue = this.highlighter.apply(value);

        this.resetTextColor();
        this.resetBoxColor();
    }

    protected void onValueChanged() {
        this.version++;
    }

    protected void onRenderVersionChange() {
    }

    protected void onSubmit() {
        this.setActive(false);
    }

    /** Whether the char can be typed at the caret. */
    protected boolean isAllowed(char ch) {
        return TextInput.isAllowed(ch);
    }

    public CharSequence getValueSpan() {
        return this.value;
    }

    public String getValue() {
        return this.value.toString();
    }

    public void setValue(String msg) {
        this.value.setLength(0);
        this.value.append(msg);
        this.clampSelection();
        this.onValueChanged();
    }

    /** Replaces a part of the text, and puts the caret after it. */
    public void replace(int start, int end, CharSequence text) {
        this.setSelection(new EditSelection(start, end));
        this.deleteSelection();
        this.append(text);
    }

    /** Colors text by its {@code §} codes, which stay in it to be edited. */
    public static TextLayout colorCodes(String text) {
        return LegacyFormatter.layout(Node.text(text), StyleSchema.DRAWN, true);
    }

    /** Colors the text whenever it changed. The layout must have the same text. */
    public void setHighlighter(Function<String, TextLayout> highlighter) {
        this.highlighter = highlighter;
        this.version++; // To color the current text.
    }

    public void setRect(IntRect rect) {
        this.rect = rect;
    }

    public void append(CharSequence value) {
        this.append(value, 0, value.length());
    }

    public void append(CharSequence value, int start, int end) {
        int len = Math.min(this.getFreeLength(), end - start);
        if (len > 0) {
            this.insert(value.subSequence(start, start + len));
        }
    }

    public void append(char value) {
        if (this.getFreeLength() > 0) {
            this.insert(String.valueOf(value));
        }
    }

    /**
     * Puts text in place of the selection, and the caret after it.
     *
     * @return whether the box accepts it
     */
    protected boolean insert(CharSequence text) {
        EditSelection sel = this.selection;
        int start = sel == null ? this.value.length() : sel.absStart();
        int end = sel == null ? start : sel.absEnd();

        var edited = new StringBuilder(this.value).replace(start, end, text.toString());
        if (!this.accepts(edited)) {
            return false;
        }
        this.value = edited;
        if (sel != null) {
            this.setSelection(new EditSelection(start + text.length()));
        }
        this.onValueChanged();
        return true;
    }

    /** Whether an edit may change the value to this one. */
    protected boolean accepts(CharSequence newValue) {
        return true;
    }

    /** @return whether nothing is selected anymore */
    public boolean deleteSelection() {
        EditSelection sel = this.selection;
        return sel == null || sel.isEmpty() || this.insert("");
    }

    public void tick() {
        ++this.tickCount;
    }

    public void charTyped(char codePoint, int key) {
        if (!this.isVisible() || !this.isActive()) {
            return;
        }

        boolean ctrlDown = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
        boolean metaDown = Keyboard.isKeyDown(Keyboard.KEY_LMETA) || Keyboard.isKeyDown(Keyboard.KEY_RMETA);
        boolean shiftDown = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);

        if (key == Keyboard.KEY_RETURN) {
            this.onSubmit();
            return;
        }

        EditSelection sel = this.selection;
        if (sel != null && (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT)) {
            int dir = (key == Keyboard.KEY_LEFT)
                ? this.getBackMoveAmount(sel, ctrlDown)
                : this.getForwardMoveAmount(sel, ctrlDown);

            if (shiftDown) {
                this.expandSelection(sel, dir);
            }
            else {
                this.moveSelection(sel, dir);
            }
        }
        else if (sel != null && (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN)) {
            int dir = this.getLineMoveAmount(sel, key == Keyboard.KEY_DOWN);
            if (dir != 0 && shiftDown) {
                this.expandSelection(sel, dir);
            }
            else if (dir != 0) {
                this.moveSelection(sel, dir);
            }
        }
        else if (sel != null && key == Keyboard.KEY_DELETE) {
            if (sel.isEmpty()) {
                this.expandSelection(sel, this.getForwardMoveAmount(sel, ctrlDown));
            }
            if (!this.deleteSelection()) {
                this.setSelection(sel);
            }
        }
        else if (sel != null && key == Keyboard.KEY_BACK) {
            if (sel.isEmpty()) {
                this.expandSelection(sel, this.getBackMoveAmount(sel, ctrlDown));
            }
            if (!this.deleteSelection()) {
                this.setSelection(sel);
            }
        }
        else if (ctrlDown || metaDown) {
            if (key == Keyboard.KEY_V) {
                this.append(ClipboardHandler.getClipboard());
            }
            else if (key == Keyboard.KEY_C) {
                boolean isSelected = sel != null && !sel.isEmpty();
                ClipboardHandler.setClipboard(
                    isSelected ? this.value.substring(sel.absStart(), sel.absEnd()) : this.value.toString());
            }
            else if (key == Keyboard.KEY_X) {
                if (sel != null && !sel.isEmpty()) {
                    ClipboardHandler.setClipboard(this.value.substring(sel.absStart(), sel.absEnd()));
                    this.deleteSelection();
                }
            }
            else if (key == Keyboard.KEY_A) {
                this.setSelection(new EditSelection(0, this.value.length()));
            }
        }
        else if (this.isAllowed(codePoint)) {
            this.append(codePoint);
        }
    }

    private int getForwardMoveAmount(EditSelection origin, boolean jump) {
        if (!jump) {
            return 1;
        }
        var matcher = BOUNDARY_PATTERN.matcher(this.value);
        int start = Math.min(origin.end(), matcher.regionEnd());
        if (matcher.find(start)) {
            return matcher.end() - start - 1;
        }
        return matcher.regionEnd() - start;
    }

    private int getBackMoveAmount(EditSelection origin, boolean jump) {
        if (!jump) {
            return -1;
        }
        int start = Math.max(0, origin.end());
        var matcher = new ReverseMatcher(BOUNDARY_PATTERN.matcher(this.value));
        if (matcher.find(start)) {
            return matcher.start() - start + 1;
        }
        return -start;
    }

    /** How far it is to the same column of the line above or below, or 0 if there is none. */
    private int getLineMoveAmount(EditSelection origin, boolean down) {
        int caret = origin.end();
        int line = this.lineAt(caret);
        int target = down ? line + 1 : line - 1;
        if (target < 0 || target >= this.lineCount()) {
            return 0;
        }
        int column = caret - this.lineStart(line);
        return Math.min(this.lineStart(target) + column, this.lineEnd(target)) - caret;
    }

    /** Where each line starts, found again only after the value changed. */
    private IntArrayList lineStarts() {
        if (this.linesVersion != this.version) {
            this.linesVersion = this.version;
            this.lineStarts.clear();
            this.lineStarts.add(0);
            for (int i = this.value.indexOf("\n"); i != -1; i = this.value.indexOf("\n", i + 1)) {
                this.lineStarts.add(i + 1);
            }
        }
        return this.lineStarts;
    }

    public int lineCount() {
        return this.lineStarts().size();
    }

    /** The text of a line, without its line break. */
    public String getLine(int line) {
        return this.value.substring(this.lineStart(line), this.lineEnd(line));
    }

    private int lineStart(int line) {
        return this.lineStarts().getInt(line);
    }

    private int lineEnd(int line) {
        return line + 1 < this.lineCount() ? this.lineStart(line + 1) - 1 : this.value.length();
    }

    /** The line that holds the offset. */
    private int lineAt(int offset) {
        IntArrayList starts = this.lineStarts();
        int i = IntArrays.binarySearch(starts.elements(), 0, starts.size(), offset);
        // Not a start: the insertion point is the next line, so the offset is in the one before.
        return i >= 0 ? i : -i - 2;
    }

    private int caret() {
        return this.selection == null ? this.value.length() : this.selection.end();
    }

    /** The line with the caret, from 0. */
    public int caretLine() {
        return this.lineAt(this.caret());
    }

    /** How many chars of its line are before the caret. */
    public int caretColumn() {
        return this.caret() - this.lineStart(this.caretLine());
    }

    public void expandSelection(EditSelection origin, int amount) {
        int end = MathF.clamp(origin.end() + amount, 0, this.value.length());
        this.setSelection(new EditSelection(origin.start(), end));
    }

    public void moveSelection(EditSelection origin, int amount) {
        int newStart = amount < 0 ? origin.absStart() : origin.absEnd();
        int newAmount = origin.isEmpty() ? amount : 0;
        int start = Math.clamp(newStart + newAmount, 0, this.value.length());
        this.setSelection(new EditSelection(start));
    }

    public void clicked(int mouseX, int mouseY, int button) {
        if (this.visible) {
            IntRect r = this.rect;
            boolean active = mouseX >= r.left() && mouseX < r.right() && mouseY >= r.top() && mouseY < r.bot();
            this.setActive(active);
        }
    }

    public void setActive(boolean active) {
        if (active) {
            if (!this.active) {
                this.active = true;
                this.tickCount = 0;
                if (this.selection == null) {
                    this.setSelection(new EditSelection(this.value.length()));
                }
            }
        }
        else {
            if (this.active) {
                // The selection stays, so a box that is focused again resumes where it was.
                this.active = false;
                this.onSubmit();
            }
        }
    }

    /** Keeps the selection inside the value after the value was replaced. */
    private void clampSelection() {
        EditSelection sel = this.selection;
        if (sel != null) {
            int length = this.value.length();
            this.setSelection(new EditSelection(Math.min(sel.start(), length), Math.min(sel.end(), length)));
        }
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    public void render(Font font) {
        if (this.renderVersion != this.version) {
            this.renderVersion = this.version;
            this.coloredValue = this.highlighter.apply(this.getValue());
            this.onRenderVersionChange();
        }

        var ts = Tesselator.instance;
        var state = ((ExTextRenderer) font).createState();

        EditSelection sel = this.active ? this.selection : null;
        IntRect rect = this.rect;
        IntPoint point = this.getValueRenderPoint();

        DrawUtil.beginFill(ts);
        DrawUtil.fillRect(ts, rect.expand(new IntBorder(1)).asFloat(), this.boxBorderColor);
        DrawUtil.fillRect(ts, rect.asFloat(), this.boxBackColor);

        if (sel != null && !sel.isEmpty()) {
            // TODO: measure selection once per change
            int i = sel.absStart();
            int left = point.x - 1 + state.measureLiteral(this.value, 0, i);
            int right = left + 1 + state.measureLiteral(this.value, i, sel.absEnd());
            var selRect = IntRect.fromEdges(left, rect.top(), right, rect.bot());

            DrawUtil.fillRect(ts, selRect.asFloat(), Rgba.fromRgba8(0, 0, 0xff, 0xa0));
        }
        DrawUtil.endFill(ts);

        int color = this.visible ? this.activeTextColor : this.inactiveTextColor;
        state.begin(ts);
        state.drawText(this.coloredValue, point.x, point.y, color);
        state.setColor(color);
        state.setShadowToColor();
        state.resetFormat();
        if (sel != null) {
            boolean showCaret = this.tickCount / 6 % 2 == 0;
            if (showCaret) {
                int width = state.measureLiteral(this.value, 0, sel.end());
                state.drawText("_", point.x + width, point.y + 1);
            }
        }
        state.end();

        this.reportTextInputArea(font);
    }

    /** Draws a line under a part of the text. */
    public void underline(Font font, int start, int end, int color) {
        var state = ((ExTextRenderer) font).createState();
        IntPoint point = this.getValueRenderPoint();
        int left = point.x + state.measureLiteral(this.value, 0, start);
        int right = left + state.measureLiteral(this.value, start, end);
        var ts = Tesselator.instance;
        DrawUtil.beginFill(ts);
        DrawUtil.fillRect(ts, IntRect.fromEdges(left, point.y + 9, right, point.y + 10).asFloat(), color);
        DrawUtil.endFill(ts);
    }

    /** Tells the IME where this box is being edited, while it has focus. */
    private void reportTextInputArea(Font font) {
        EditSelection sel = this.selection;
        if (!this.active || sel == null) {
            return;
        }
        int caretX = this.getValueRenderPoint().x
            + ((ExTextRenderer) font).createState().measureLiteral(this.value, 0, sel.end());
        TextInputArea.report(this.rect.asFloat(), caretX);
    }

    public IntPoint getValueRenderPoint() {
        IntRect rect = this.rect;
        int x = rect.x + 4;
        int y = rect.y + (rect.h - 8) / 2;
        return new IntPoint(x, y);
    }

    public @Nullable EditSelection getSelection() {
        return this.selection;
    }

    public EditSelection getSelectionOrFull() {
        if (this.selection == null) {
            return new EditSelection(0, this.value.length());
        }
        return this.selection;
    }

    private void setSelection(@Nullable EditSelection selection) {
        this.selection = selection;
    }

    public int getVersion() {
        return this.version;
    }

    public int getMaxLength() {
        return this.maxLength;
    }

    public void setMaxLength(int length) {
        this.maxLength = length;
    }

    public int getLength() {
        return this.value.length();
    }

    /** How many chars can be typed, which would replace the selection. */
    public int getFreeLength() {
        int selected = this.selection == null ? 0 : this.selection.length();
        return this.getMaxLength() - this.getLength() + selected;
    }

    public IntRect getRect() {
        return this.rect;
    }

    public int getTickCount() {
        return this.tickCount;
    }

    public boolean isActive() {
        return this.active;
    }

    public boolean isVisible() {
        return this.visible;
    }

    public int getActiveTextColor() {
        return activeTextColor;
    }

    public void setActiveTextColor(int color) {
        this.activeTextColor = color;
    }

    public void resetActiveTextColor() {
        this.setActiveTextColor(Rgba.fromRgb8(0xe0, 0xe0, 0xe0));
    }

    public int getInactiveTextColor() {
        return inactiveTextColor;
    }

    public void setInactiveTextColor(int color) {
        this.inactiveTextColor = color;
    }

    public void resetInactiveTextColor() {
        this.setInactiveTextColor(Rgba.fromRgb8(0x70, 0x70, 0x70));
    }

    public void resetTextColor() {
        this.resetActiveTextColor();
        this.resetInactiveTextColor();
    }

    public int getBoxBackColor() {
        return this.boxBackColor;
    }

    public void setBoxBackColor(int value) {
        this.boxBackColor = value;
    }

    public void resetBoxBackColor() {
        this.setBoxBackColor(Rgba.BLACK);
    }

    public int getBoxBorderColor() {
        return this.boxBorderColor;
    }

    public void setBoxBorderColor(int value) {
        this.boxBorderColor = value;
    }

    public void resetBoxBorderColor() {
        this.setBoxBorderColor(Rgba.fromRgb8(0xa0, 0xa0, 0xa0));
    }

    public void resetBoxColor() {
        this.resetBoxBackColor();
        this.resetBoxBorderColor();
    }
}
