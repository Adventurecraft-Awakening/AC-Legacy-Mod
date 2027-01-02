package dev.adventurecraft.awakening.client.gui;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.LiteralMessage;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.chat.ChatFormat;
import dev.adventurecraft.awakening.chat.LegacyFormatter;
import dev.adventurecraft.awakening.client.gui.components.AC_EditBox;
import dev.adventurecraft.awakening.client.gui.components.SuggestionPopup;
import dev.adventurecraft.awakening.client.gui.components.WrappedText;
import dev.adventurecraft.awakening.common.ServerCommandSource;
import dev.adventurecraft.awakening.common.ServerCommands;
import dev.adventurecraft.awakening.common.TextRendererState;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.ExMinecraft;
import dev.adventurecraft.awakening.extension.client.entity.player.ExAbstractClientPlayerEntity;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.js.CodeColors;
import dev.adventurecraft.awakening.js.CodeHighlighter;
import dev.adventurecraft.awakening.js.CodeSite;
import dev.adventurecraft.awakening.js.CodeSuggestion;
import dev.adventurecraft.awakening.js.CodeTree;
import dev.adventurecraft.awakening.js.ScopeInspector;
import dev.adventurecraft.awakening.js.TypeLabel;
import dev.adventurecraft.awakening.layout.IntPoint;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.text.LayoutFormatter;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.util.DrawUtil;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.MultiplayerLocalPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.Tesselator;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.Context;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Suggests commands and code for a chat box, and colors them.
 * <p>
 * Like in modern vanilla, the list opens by itself in commands, including the code of {@code /eval}. Other text
 * is a message, and only has suggestions for {@code §} codes, right after a {@code §}. Servers don't get those.
 * <p>
 * Code is parsed at once, as its colors need that. Finding out what the cursor is at, and matching and sorting names,
 * happen in the background. What looks at the objects of scripts runs on the main thread, as they can change at any
 * time there. An answer that comes after the text changed again is dropped.
 */
@Environment(EnvType.CLIENT)
final class ChatSuggestions {

    /** When to open the list. */
    enum Mode {
        /** After text was typed: if there is something to complete, or no code yet. Not after each operator. */
        TYPED,
        /** Because the player asked for it. */
        ASKED,
        /** Never; only show how to call the function around the cursor. */
        HINT_ONLY
    }

    private static final Executor BACKGROUND = Executors.newThreadPerTaskExecutor(
        Thread.ofVirtual().name("Chat-Suggestions-", 0).factory());

    private static final int ROW_HEIGHT = 12;
    /** The room below the box for {@link #result}. */
    static final int RESULT_HEIGHT = ROW_HEIGHT;

    private final LocalPlayer player;
    private final AC_EditBox box;
    private final Executor mainThread = ((ExMinecraft) Minecraft.instance).getMainExecutor();
    private final SuggestionPopup popup = new SuggestionPopup();

    /** The code that was parsed last. */
    private @Nullable CodeTree tree;
    /** Where the code starts in the text that was colored last, or -1 if it has none. */
    private int codeStart = -1;

    private final CallHint hint = new CallHint();
    private int offset;
    /** The suggestion that is in the text. While it is still the selected one, Tab replaces it by the next. */
    private @Nullable Suggestion typed;
    /** Where the suggestion ends that this list put in the text, or -1 if it hasn't yet. */
    private int typedEnd;

    /** What the code in the box would result in, or null if that isn't known. */
    private @Nullable TextLayout result;
    /** The version of the text that the result is for. */
    private int resultVersion = -1;
    /** Whether {@link #result} is still the one of an earlier text. */
    private boolean isResultPending;

    /** Counts the requests, to tell which one an answer is for. */
    private int request;
    private boolean isPending;
    private boolean acceptWhenReady;

    /**
     * @param offset where the text begins that the ranges of the suggestions are for
     * @param call the call around the cursor, if its signatures aren't empty
     * @param owner the type that the function of the call is a member of, or empty
     */
    private record Answer(
        int offset,
        List<? extends Suggestion> suggestions,
        @Nullable CodeSite.Call call,
        List<ScopeInspector.Signature> signatures,
        TypeLabel owner
    ) {
    }

    private record Names(
        CodeSite site,
        List<ScopeInspector.Member> members,
        List<ScopeInspector.Signature> signatures,
        TypeLabel owner
    ) {
    }

    ChatSuggestions(LocalPlayer player, AC_EditBox box) {
        this.player = player;
        this.box = box;
        box.setHighlighter(this::highlight);
    }

    private static boolean isCommand(String text) {
        return text.startsWith(ServerCommandSource.COMMAND_PROMPT);
    }

    private CommandDispatcher<ServerCommandSource> getDispatcher() {
        return ((ExAbstractClientPlayerEntity) this.player).getCommandDispatcher();
    }

    private ParseResults<ServerCommandSource> parse(String command) {
        var reader = new StringReader(command.substring(ServerCommandSource.COMMAND_PROMPT.length()));
        var source = ((ExAbstractClientPlayerEntity) this.player).createCommandSource();
        return this.getDispatcher().parse(reader, source);
    }

    /** Where code starts in the text, or -1 if there is none. */
    private int findCode(String text) {
        return isCommand(text) ? this.findCode(this.parse(text)) : -1;
    }

    private int findCode(ParseResults<ServerCommandSource> parsed) {
        var end = parsed.getContext().findSuggestionContext(parsed.getReader().getTotalLength());
        boolean isCode = end.parent == this.getDispatcher().getRoot().getChild(ServerCommands.EVAL);
        return isCode ? ServerCommandSource.COMMAND_PROMPT.length() + end.startPos : -1;
    }

    /**
     * Whether messages go to a vanilla server. It disconnects players who send a char that vanilla's font.txt lacks,
     * such as {@code §} and the backtick, or more than 100 chars.
     */
    boolean isOnVanillaServer() {
        // TODO: tell servers with AdventureCraft apart, which don't need these limits.
        return this.player instanceof MultiplayerLocalPlayer;
    }

    private ScopeInspector createInspector() {
        var script = ((ExWorld) this.player.level).getScript();
        return new ScopeInspector(script.getContext(), script.runScope);
    }

    /** Lays out text that shows {@code §} codes as they are. */
    private static TextLayout layout(Node node) {
        return TextLayout.of(node, StyleSchema.DRAWN);
    }

    /** Writes a command up to an offset, in the colors of its parts. What Brigadier can't read stays plain. */
    private static void writeCommand(
        LayoutFormatter out,
        String text,
        int to,
        ParseResults<ServerCommandSource> parsed
    ) {
        int written = 0;
        for (var context = parsed.getContext(); context != null; context = context.getChild()) {
            for (var part : context.getNodes()) {
                int end = ServerCommandSource.COMMAND_PROMPT.length() + part.getRange().getEnd();
                if (end > to) {
                    break; // Code has colors of its own.
                }
                // The first word is colored with the slash.
                int start = written == 0 ? 0 : ServerCommandSource.COMMAND_PROMPT.length() + part.getRange().getStart();
                out.write(text.substring(written, start));
                CodeColors.write(out, text.substring(start, end), colorOf(part.getNode(), context.getArguments()));
                written = end;
            }
        }
        out.write(text.substring(written, to));
    }

    private static int colorOf(
        CommandNode<ServerCommandSource> node,
        Map<String, ParsedArgument<ServerCommandSource, ?>> arguments
    ) {
        if (node instanceof LiteralCommandNode) {
            return CodeColors.COMMAND;
        }
        return switch (arguments.get(node.getName()).getResult()) {
            case Number _ -> CodeColors.NUMBER;
            case Boolean _ -> CodeColors.KEYWORD;
            case String _ -> CodeColors.STRING;
            default -> CodeColors.PROPERTY; // Such as the path of /data.
        };
    }

    private TextLayout highlight(String text) {
        this.codeStart = -1;
        if (!isCommand(text)) {
            return AC_EditBox.colorCodes(text);
        }
        var parsed = this.parse(text);
        int start = this.findCode(parsed);
        this.codeStart = start;
        // Codes in code only get their color once it runs.
        var out = start < 0 ? new LegacyFormatter(StyleSchema.DRAWN, true) : new LayoutFormatter(StyleSchema.DRAWN);
        writeCommand(out, text, start < 0 ? text.length() : start, parsed);
        if (start < 0) {
            return out.build();
        }
        // At once and not in the background, so that the colors never belong to an earlier text.
        CodeTree code = this.parseCode(text.substring(start));
        try {
            CodeHighlighter.highlight(code, this.createInspector()::colorOf, out);
        }
        catch (StackOverflowError ex) {
            return layout(Node.text(text)); // Rhino visits nested code recursively, such as a sum of 100,000 numbers.
        }
        return out.build();
    }

    /** Parses code once for both its colors and its suggestions. */
    private CodeTree parseCode(String code) {
        if (this.tree == null || !this.tree.source().equals(code)) {
            Context context = ((ExWorld) this.player.level).getScript().getContext();
            this.tree = CodeTree.parse(code).checkRegExps(context);
        }
        return this.tree;
    }

    /** Finds the mistake at the cursor, or else the first, as the others are often only there because of it. */
    private @Nullable CodeTree.Mistake findMistake() {
        if (this.codeStart < 0 || this.tree.mistakes().isEmpty()) {
            return null;
        }
        int cursor = this.box.getSelectionOrFull().end() - this.codeStart;
        for (CodeTree.Mistake mistake : this.tree.mistakes()) {
            // Not right after it, where the caret is while typing.
            if (mistake.start() <= cursor && cursor < mistake.end()) {
                return mistake;
            }
        }
        return this.tree.mistakes().getFirst();
    }

    /** Looks for suggestions at the cursor. The current ones stay until there is an answer. */
    void update(Mode mode) {
        int request = this.startRequest();
        this.isPending = true;

        String text = this.box.getValue();
        int cursor = Math.min(this.box.getSelectionOrFull().end(), text.length());
        int start = this.findCode(text);
        CompletableFuture<Answer> answer;
        if (start >= 0 && cursor >= start) {
            answer = this.suggestCode(this.parseCode(text.substring(start)), cursor - start, start, mode, request);
        }
        else if (isCommand(text)) {
            answer = this.suggestCommands(text, cursor, mode);
        }
        else {
            answer = CompletableFuture.completedFuture(null);
        }
        if (mode != Mode.HINT_ONLY && cursor > 0 && text.charAt(cursor - 1) == ChatFormat.CODE_PREFIX &&
            !this.isOnVanillaServer()) {
            answer = answer.thenApply(other -> suggestCodes(cursor - 1, other));
        }

        answer.whenCompleteAsync(
            (result, error) -> {
                if (error != null) {
                    ACMod.JS_LOGGER.error("Failed to find suggestions for \"{}\".", text, error);
                }
                if (request == this.request) {
                    this.show(result);
                }
            }, this.mainThread
        );
    }

    /**
     * Suggests the {@code §} codes.
     *
     * @param start where the {@code §} is
     * @param other the answer without them, whose hint stays
     */
    private static Answer suggestCodes(int start, @Nullable Answer other) {
        var suggestions = Arrays.stream(ChatFormat.values())
            .filter(ChatFormat::isLegacyCode)
            .map(format -> new Suggestion(
                new StringRange(start, start + 1), format.toString(), new LiteralMessage(format.getName().replace('_', ' '))))
            .toList();
        return other == null
            ? new Answer(0, suggestions, null, List.of(), TypeLabel.NONE)
            : new Answer(0, suggestions, other.call, other.signatures, other.owner);
    }

    private CompletableFuture<Answer> suggestCommands(String text, int cursor, Mode mode) {
        int start = ServerCommandSource.COMMAND_PROMPT.length();
        if (mode == Mode.HINT_ONLY || cursor < start) {
            return CompletableFuture.completedFuture(null);
        }
        return this.getDispatcher().getCompletionSuggestions(this.parse(text), cursor - start).thenApply(suggestions ->
            new Answer(start, suggestions.getList(), null, List.of(), TypeLabel.NONE));
    }

    private CompletableFuture<Answer> suggestCode(CodeTree code, int cursor, int offset, Mode mode, int request) {
        return CompletableFuture
            .supplyAsync(() -> CodeSite.locate(code, cursor), BACKGROUND)
            .thenApplyAsync(site -> request == this.request ? this.findNames(code, site, mode) : null, this.mainThread)
            .thenApplyAsync(
                names -> names == null ? null : new Answer(
                    offset,
                    CodeSuggestion.match(names.site, names.members),
                    names.site.call(),
                    names.signatures,
                    names.owner
                ), BACKGROUND
            );
    }

    /** Works out the result again. The current one stays until there is an answer. */
    private void updateResult() {
        int version = this.box.getVersion();
        this.resultVersion = version;

        String text = this.box.getValue();
        int start = this.findCode(text);
        this.isResultPending = start >= 0;
        if (start < 0) {
            this.result = null;
            return;
        }
        CompletableFuture
            .supplyAsync(() -> CodeSite.parseExpression(CodeSite.preferObject(text.substring(start))), BACKGROUND)
            .thenApplyAsync(code -> code == null ? null : this.createInspector().preview(code), this.mainThread)
            .whenCompleteAsync(
                (result, error) -> {
                    if (error != null) {
                        ACMod.JS_LOGGER.error("Failed to preview the result of \"{}\".", text, error);
                    }
                    if (version == this.resultVersion) {
                        this.isResultPending = false;
                        this.result = result;
                    }
                }, this.mainThread
            );
    }

    private Names findNames(CodeTree code, CodeSite site, Mode mode) {
        ScopeInspector inspector = this.createInspector();
        boolean showsList = switch (mode) {
            case ASKED -> true;
            case TYPED ->
                site.kind() == CodeSite.Kind.MEMBER || !site.prefix().isEmpty() || code.source().isBlank();
            case HINT_ONLY -> false;
        };
        return new Names(
            site,
            showsList ? inspector.findMembers(site) : List.of(),
            site.call() == null ? List.of() : inspector.findSignatures(site.call().callee()),
            site.call() == null ? TypeLabel.NONE : inspector.findOwner(site.call().callee())
        );
    }

    private void show(@Nullable Answer answer) {
        this.isPending = false;
        if (answer == null) {
            this.close();
            return;
        }
        this.offset = answer.offset;
        this.hint.update(answer.call, answer.signatures, answer.owner);
        this.typed = null;
        this.typedEnd = -1;
        this.popup.open(answer.suggestions, this::describe);
        if (this.acceptWhenReady) {
            this.typeSelected();
        }
    }

    private SuggestionPopup.Row describe(Suggestion suggestion) {
        String name = suggestion.getText();
        if (!(suggestion instanceof CodeSuggestion code)) {
            String tooltip = suggestion.getTooltip() == null ? "" : suggestion.getTooltip().getString();
            if (name.charAt(0) == ChatFormat.CODE_PREFIX) {
                return new SuggestionPopup.Row(AC_EditBox.colorCodes(name), layout(Node.text(tooltip)));
            }
            var out = new LayoutFormatter(StyleSchema.DRAWN);
            CodeColors.write(out, name, this.colorOf(suggestion));
            return new SuggestionPopup.Row(out.build(), layout(Node.text(tooltip)));
        }
        try {
            ScopeInspector.Description description = this.createInspector().describe(code.member());
            int color = description.nameColor() == 0 ? SuggestionPopup.NAME_COLOR : description.nameColor();
            var count = layout(Node.text(ScopeInspector.describeOverloads(description.overloads().size())));
            return new SuggestionPopup.Row(
                layoutName(code, color), description.detail(), count, description.overloads());
        }
        catch (RuntimeException ex) {
            // The list is still useful without it.
            ACMod.JS_LOGGER.error("Failed to describe \"{}\".", name, ex);
            return new SuggestionPopup.Row(layout(Node.text(name)), layout(Node.EMPTY));
        }
    }

    /** The color that a part of a command has once it is typed. */
    private int colorOf(Suggestion suggestion) {
        String typed = this.box.getValue();
        // The list may still be the one of an earlier, longer text.
        int start = Math.min(this.offset + suggestion.getRange().getStart(), typed.length());
        String text = typed.substring(0, start) + suggestion.getText();
        var context = this.parse(text).getContext().getLastChild();
        if (context.getNodes().isEmpty()) {
            return SuggestionPopup.NAME_COLOR;
        }
        var part = context.getNodes().getLast();
        boolean isWhole = ServerCommandSource.COMMAND_PROMPT.length() + part.getRange().getEnd() == text.length();
        return isWhole ? colorOf(part.getNode(), context.getArguments()) : SuggestionPopup.NAME_COLOR;
    }

    /** Darkens what wasn't typed, to show why the name is in the list. */
    private static TextLayout layoutName(CodeSuggestion code, int color) {
        String name = code.getText();
        int start = code.matchStart();
        int end = code.matchEnd();
        int restColor = start == end ? color : CodeColors.darken(color);
        var out = new LayoutFormatter(StyleSchema.DRAWN);
        CodeColors.write(out, name.substring(0, start), restColor);
        CodeColors.write(out, name.substring(start, end), color);
        CodeColors.write(out, name.substring(end), restColor);
        return out.build();
    }

    /**
     * What Tab does: opens the list, then types the selected suggestion, then replaces it by the next one.
     *
     * @param isBackwards whether to take the previous one instead of the next
     */
    void tab(boolean isBackwards) {
        if (this.isPending) {
            this.acceptWhenReady = true; // The list may still be the one of an earlier text.
        }
        else if (this.popup.isOpen()) {
            if (this.popup.getSelected() == this.typed) { // Not if the keyboard selected another one.
                this.popup.moveSelection(isBackwards ? -1 : 1);
            }
            this.typeSelected();
        }
        else {
            this.update(Mode.ASKED);
        }
    }

    /** The list stays open, to pick another one. */
    private void typeSelected() {
        Suggestion suggestion = this.popup.getSelected();
        if (suggestion != null) {
            StringRange range = suggestion.getRange();
            int start = this.offset + range.getStart();
            int end = this.typedEnd >= 0 ? this.typedEnd : this.offset + range.getEnd();
            this.box.replace(start, end, suggestion.getText());
            this.typed = suggestion;
            this.typedEnd = this.box.getSelectionOrFull().end(); // Less than the whole suggestion if the box is full.
        }
    }

    /**
     * Selects another suggestion, or another overload in the hint if there is no list.
     *
     * @return false if there is neither
     */
    boolean moveSelection(int amount) {
        if (!this.popup.isOpen()) {
            return this.hint.moveSelection(amount);
        }
        this.popup.moveSelection(amount);
        this.typed = null;
        return true;
    }

    /**
     * What Escape does: closes the list, or else the hint.
     *
     * @return false if there was neither
     */
    boolean closeTopmost() {
        if (!this.popup.isOpen()) {
            return this.hint.dismiss();
        }
        this.popup.close();
        if (this.isPending) {
            this.update(Mode.HINT_ONLY); // Or the answer would open the list again.
        }
        return true;
    }

    /** @return whether the mouse is over the list or its panel */
    boolean scroll(IntPoint mouse, int amount) {
        return this.popup.scroll(mouse, amount);
    }

    /** @return whether the mouse is over the list */
    boolean click(IntPoint mouse) {
        if (!this.popup.selectAt(mouse)) {
            return false;
        }
        // Otherwise the list is the one of an earlier text, and its ranges don't fit this one.
        if (!this.isPending) {
            this.typeSelected();
        }
        return true;
    }

    /** Drops all that is shown, and any answer that is still to come. */
    void close() {
        this.startRequest();
        this.isPending = false;
        this.popup.close();
        this.hint.clear();
    }

    private int startRequest() {
        this.acceptWhenReady = false;
        return ++this.request;
    }

    void render(Font font, int screenWidth, IntPoint mouse) {
        if (this.resultVersion != this.box.getVersion()) {
            this.updateResult();
        }
        int maxWidth = screenWidth - this.box.getValueRenderPoint().x - 4;
        CodeTree.Mistake mistake = this.findMistake();
        if (mistake != null) {
            this.renderLines(font, this.tree.mistakes());
        }
        int rowBottom = this.box.getRect().bot() + 1 + ROW_HEIGHT;
        if (this.result != null) {
            this.renderRow(font, this.result, rowBottom, maxWidth, SuggestionPopup.DETAIL_COLOR);
        }
        else if (mistake != null) { // Code with a mistake has no result.
            this.renderRow(font, layout(Node.text(mistake.message())), rowBottom, maxWidth, CodeColors.ERROR);
        }

        int bottom = this.box.getRect().top() - 2;
        if (this.hint.getText() != null) {
            bottom = this.renderHint(font, bottom, maxWidth) - 1;
        }

        Suggestion selected = this.popup.getSelected();
        if (selected != null) {
            CharSequence text = this.box.getValueSpan();
            int start = Math.min(this.offset + selected.getRange().getStart(), text.length());
            int width = ((ExTextRenderer) font).createState().measureLiteral(text, 0, start);
            int x = this.box.getValueRenderPoint().x + width;
            this.popup.render(font, x, bottom, screenWidth, mouse);
            this.renderRest(font, text, start);
        }
    }

    /** Draws a line under each mistake in the code. */
    private void renderLines(Font font, List<CodeTree.Mistake> mistakes) {
        CharSequence text = this.box.getValueSpan();
        IntPoint point = this.box.getValueRenderPoint();
        TextRendererState state = ((ExTextRenderer) font).createState();
        var ts = Tesselator.instance;
        DrawUtil.beginFill(ts);
        for (CodeTree.Mistake mistake : mistakes) {
            int start = this.codeStart + mistake.start();
            int left = point.x + state.measureLiteral(text, 0, start);
            int right = left + state.measureLiteral(text, start, this.codeStart + mistake.end());
            var line = IntRect.fromEdges(left, point.y + 9, right, point.y + 10);
            DrawUtil.fillRect(ts, line.asFloat(), CodeColors.ERROR);
        }
        DrawUtil.endFill(ts);
    }

    /** Shows the rest of the selected suggestion after the text, if the caret is there. */
    private void renderRest(Font font, CharSequence text, int start) {
        String name = this.popup.getSelected().getText();
        String typed = text.subSequence(start, text.length()).toString();
        EditSelection selection = this.box.getSelectionOrFull();
        if (!name.startsWith(typed) || !selection.isEmpty() || selection.end() != text.length()) {
            return;
        }
        IntPoint point = this.box.getValueRenderPoint();
        TextRendererState state = ((ExTextRenderer) font).createState();
        int width = state.measureLiteral(text, 0, text.length());
        var rest = layout(Node.text(name.substring(typed.length())));
        state.begin(Tesselator.instance);
        state.drawText(rest, point.x + width, point.y, Rgba.fromRgb8(0x80, 0x80, 0x80));
        state.end();
    }

    /** @return the upper edge of the hint */
    private int renderHint(Font font, int bottom, int maxWidth) {
        TextRendererState state = ((ExTextRenderer) font).createState();
        var text = new WrappedText(List.of(this.hint.getCounter()), List.of(this.hint.getText()), state, maxWidth);

        int top = bottom - text.height() - 2;
        this.fillBackground(top, bottom, text.width());
        int x = this.box.getValueRenderPoint().x;
        state.begin(Tesselator.instance);
        text.draw(state, x, top + 2, 0, text.height(), Rgba.WHITE);
        state.end();
        return top;
    }

    /** Draws a line of text on a dark background. */
    private void renderRow(Font font, TextLayout text, int bottom, int maxWidth, int color) {
        TextRendererState state = ((ExTextRenderer) font).createState();
        this.fillBackground(bottom - ROW_HEIGHT, bottom, Math.min(state.measure(text), maxWidth));
        state.begin(Tesselator.instance);
        SuggestionPopup.drawText(state, text, this.box.getValueRenderPoint().x, bottom - 10, maxWidth, color);
        state.end();
    }

    /** @param width that of the text, which starts below or above the text in the box */
    private void fillBackground(int top, int bottom, int width) {
        // From the left edge of the box, or the first letters of the messages behind it stick out.
        int right = this.box.getValueRenderPoint().x + width + 2;
        var rect = IntRect.fromEdges(this.box.getRect().left() - 1, top, right, bottom);
        var ts = Tesselator.instance;
        DrawUtil.beginFill(ts);
        DrawUtil.fillRect(ts, rect.asFloat(), SuggestionPopup.BACKGROUND_COLOR);
        DrawUtil.endFill(ts);
    }
}
