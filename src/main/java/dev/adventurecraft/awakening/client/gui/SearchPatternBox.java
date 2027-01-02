package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.client.gui.components.AC_EditBox;
import dev.adventurecraft.awakening.client.gui.components.WrappedText;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.gui.components.ExButton;
import dev.adventurecraft.awakening.extension.client.gui.screen.ExScreen;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.js.CodeColors;
import dev.adventurecraft.awakening.js.CodeHighlighter;
import dev.adventurecraft.awakening.js.CodeTree;
import dev.adventurecraft.awakening.layout.IntPoint;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.text.LayoutFormatter;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.util.DrawUtil;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.locale.I18n;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class SearchPatternBox {

    private final AC_EditBox textBox; // TODO: use AC_ValueBox<Pattern>
    private final Font font;
    private final IntRect messageArea;
    private final Button matchCaseButton;
    private final Button matchWordsButton;
    private final Button useRegexButton;
    private final Map<Button, String> tooltipKeys;

    private boolean matchCase;
    private boolean matchWords;
    private boolean useRegex;

    private boolean dirty;
    private @Nullable Pattern pattern;
    private @Nullable CodeTree.Mistake mistake;

    /** @param messageArea whose width messages below the box fill */
    public SearchPatternBox(Screen parent, IntRect layoutRect, IntRect messageArea) {
        this.textBox = new AC_EditBox(layoutRect, "");
        this.font = ((ExScreen) parent).getFont();
        this.messageArea = messageArea;

        this.matchCaseButton = new Button(10001, 0, 0, "");
        this.matchWordsButton = new Button(10002, 0, 0, "");
        this.useRegexButton = new Button(10003, 0, 0, "");
        this.tooltipKeys = Map.of(
            this.matchCaseButton, "filePicker.matchCase",
            this.matchWordsButton, "filePicker.matchWords",
            this.useRegexButton, "filePicker.useRegex"
        );
        this.setRect(layoutRect);

        var buttonList = (List<Button>) parent.buttons;
        buttonList.add(this.matchCaseButton);
        buttonList.add(this.matchWordsButton);
        buttonList.add(this.useRegexButton);

        this.refreshButtonLabels();
    }

    /** The width of the buttons on the left of the box. */
    public static int getButtonsWidth(int boxHeight) {
        return (boxHeight + 1) * 3;
    }

    public void setRect(IntRect rect) {
        this.textBox.setRect(rect);

        int bW = getButtonsWidth(rect.h) / 3;
        int bX = rect.x - 1;
        int bY = rect.y;
        int bH = rect.h - 1;

        ((ExButton) this.matchCaseButton).setRect(bX - bW * 3, bY, bW, bH);
        ((ExButton) this.matchWordsButton).setRect(bX - bW * 2, bY, bW, bH);
        ((ExButton) this.useRegexButton).setRect(bX - bW, bY, bW, bH);
    }

    public void markDirty() {
        this.dirty = true;
    }

    public void charTyped(char codepoint, int key) {
        this.textBox.charTyped(codepoint, key);
        this.markDirty();
    }

    public void clicked(IntPoint mouseLocation, int buttonIndex) {
        this.textBox.clicked(mouseLocation.x, mouseLocation.y, buttonIndex);
    }

    public boolean buttonClicked(Button button) {
        if (button.active && this.handleButtonClick(button)) {
            this.markDirty();
            return true;
        }
        return false;
    }

    public @Nullable String getTooltip(Button button) {
        String key = this.tooltipKeys.get(button);
        return key == null ? null : I18n.getInstance().get(key);
    }

    private boolean handleButtonClick(Button button) {
        if (button == this.matchCaseButton) {
            this.matchCase = !this.matchCase;
            return true;
        }
        else if (button == this.matchWordsButton) {
            this.matchWords = !this.matchWords;
            return true;
        }
        else if (button == this.useRegexButton) {
            this.useRegex = !this.useRegex;
            return true;
        }
        return false;
    }

    public void tick() {
        this.textBox.tick();
    }

    public void render() {
        this.textBox.render(this.font);

        if (this.mistake != null) {
            this.renderMistake(this.mistake);
        }
    }

    public @Nullable Pattern getPattern() {
        if (this.dirty) {
            String text = this.textBox.getValue();
            if (text == null) {
                text = "";
            }
            this.mistake = null;
            this.refreshButtonLabels();
            this.pattern = this.compilePattern(text);
            this.textBox.setHighlighter(this::highlight); // The colors depend on the toggle.
            this.dirty = false;
        }
        return this.pattern;
    }

    /** Colors regular expressions like in chat. */
    private TextLayout highlight(String text) {
        if (!this.useRegex) {
            return AC_EditBox.colorCodes(text);
        }
        var out = new LayoutFormatter(StyleSchema.DRAWN);
        CodeHighlighter.highlightRegExp(text, 0, text.length(), CodeHighlighter.JAVA_REGEXP_PIECE, out);
        return out.build();
    }

    private @Nullable Pattern compilePattern(String pattern) {
        if (pattern.isEmpty()) {
            return null;
        }

        if (!this.useRegex) {
            pattern = Pattern.quote(pattern);
        }

        int flags = 0;
        if (!this.matchCase) {
            flags |= Pattern.CASE_INSENSITIVE;
        }

        try {
            Pattern typed = Pattern.compile(pattern, flags);
            // Only now, so that a mistake is where it was typed.
            return this.matchWords ? compileWords(pattern, flags) : typed;
        }
        catch (PatternSyntaxException ex) {
            this.mistake = findMistake(ex);
            return null;
        }
    }

    /** Only finds whole words. The pattern may end in a quote or a comment, which would go on without an end. */
    private static Pattern compileWords(String pattern, int flags) {
        PatternSyntaxException mistake = null;
        for (String end : List.of("", "\\E", "\\E\n")) {
            try {
                return Pattern.compile("\\b(?:" + pattern + end + ")\\b", flags);
            }
            catch (PatternSyntaxException ex) {
                mistake = ex; // The pattern itself is fine, so it needs another end.
            }
        }
        throw mistake;
    }

    /** Finds the piece that the mistake is in, as Java only tells a position in or after it. */
    private static CodeTree.Mistake findMistake(PatternSyntaxException error) {
        String pattern = error.getPattern();
        int index = error.getIndex();
        if (error.getDescription().startsWith("Unmatched closing")) {
            index++; // The only one that is before its char.
        }
        index = Math.clamp(index, 0, pattern.length() - 1);

        Matcher pieces = CodeHighlighter.JAVA_REGEXP_PIECE.matcher(pattern);
        while (pieces.find()) {
            if (pieces.start() <= index && index < pieces.end()) {
                return new CodeTree.Mistake(error.getDescription(), pieces.start(), pieces.end());
            }
        }
        return new CodeTree.Mistake(error.getDescription(), index, index + 1);
    }

    private void setButtonLabel(Button button, boolean enabled, String message) {
        String style = enabled ? "§a" : "§7";
        button.message = style + message;
    }

    private void refreshButtonLabels() {
        this.setButtonLabel(this.matchCaseButton, this.matchCase, "Cc");
        this.setButtonLabel(this.matchWordsButton, this.matchWords, "W");
        this.setButtonLabel(this.useRegexButton, this.useRegex, ".*");
    }

    private void renderMistake(CodeTree.Mistake mistake) {
        IntRect area = this.messageArea;
        var state = ((ExTextRenderer) this.font).createState();
        var message = TextLayout.of(Node.text(mistake.message()), StyleSchema.DRAWN);
        var text = new WrappedText(List.of("Regex:"), List.of(message), state, area.width() - 8, 0);
        int y = this.textBox.getRect().bot() + 4;

        var ts = Tesselator.instance;
        DrawUtil.beginFill(ts);

        int length = this.textBox.getLength(); // The text can be newer than the mistake.
        this.textBox.underline(
            ts, this.font, Math.min(mistake.start(), length), Math.min(mistake.end(), length), CodeColors.ERROR);

        // Over the header of the columns.
        var back = IntRect.fromEdges(area.left(), y - 2, area.right(), y + text.height());
        DrawUtil.fillRect(ts, back.asFloat(), Rgba.fromRgba8(0, 0, 0, 0xe0));
        DrawUtil.endFill(ts);

        state.begin(ts);
        text.draw(state, area.left() + 4, y, 0, text.height(), CodeColors.ERROR);
        state.end();
    }

    public boolean isActive() {
        return this.textBox.isActive();
    }

    public IntRect getBoxRect() {
        return this.textBox.getRect();
    }
}
