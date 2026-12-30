package dev.adventurecraft.awakening.client.gui;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.client.gui.components.AC_EditBox;
import dev.adventurecraft.awakening.common.ServerCommandSource;
import dev.adventurecraft.awakening.extension.client.entity.player.ExAbstractClientPlayerEntity;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.js.CodeSuggestion;
import dev.adventurecraft.awakening.js.Evaluator;
import dev.adventurecraft.awakening.layout.IntBorder;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.util.DrawUtil;
import dev.adventurecraft.awakening.util.StringUtil;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.MultiplayerLocalPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.Tesselator;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.input.Keyboard;
import org.mozilla.javascript.*;
import org.mozilla.javascript.ast.*;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

@Environment(EnvType.CLIENT)
public class AC_ChatScreen extends Screen {

    public static final String JS_PROMPT = "/eval ";

    private static final int HISTORY_LIMIT = 1000;

    /** The folders in chat_history for saves, for maps edited without a save, and for servers. */
    private static final String SAVE_HISTORY_DIR = "saves";
    private static final String MAP_HISTORY_DIR = "maps";
    private static final String SERVER_HISTORY_DIR = "servers";

    protected final LocalPlayer player;

    private ChatHistory history;

    protected AC_EditBox messageBox;

    private @Nullable CompletableFuture<Suggestions> suggestionFuture;

    public AC_ChatScreen(LocalPlayer player) {
        this.player = player;
        this.reloadHistory();
    }

    protected void reloadHistory() {
        this.history = openHistory(this.player);
    }

    private static ChatHistory openHistory(LocalPlayer player) {
        Path file = isHistoryOn(player) ? getHistoryFile(player) : null;
        var history = new ChatHistory(HISTORY_LIMIT, file);
        try {
            history.load();
        }
        catch (IOException ex) {
            ACMod.LOGGER.error("Failed to load chat history \"{}\".", file, ex);
        }
        return history;
    }

    /** On by default in local worlds, but not on servers, where commands to log in are typed in chat. */
    public static boolean isHistoryOn(LocalPlayer player) {
        return ChatHistory.isOn(getHistoryFile(player), !(player instanceof MultiplayerLocalPlayer));
    }

    /** One file per save, per map edited without a save, and per server. */
    public static Path getHistoryFile(LocalPlayer player) {
        if (player instanceof MultiplayerLocalPlayer remotePlayer) {
            var address = (InetSocketAddress) remotePlayer.connection.connection.getRemoteAddress();
            // Windows doesn't allow the colons of an IPv6 address.
            String host = address.getHostString().toLowerCase(Locale.ROOT).replace(':', '-');
            return getHistoryFile(SERVER_HISTORY_DIR, host + "_" + address.getPort());
        }

        var level = (ExWorld) player.level;
        File saveDir = level.getSaveDir();
        File dir = saveDir != null ? saveDir : level.getLevelDir();
        return getHistoryFile(saveDir != null ? SAVE_HISTORY_DIR : MAP_HISTORY_DIR, dir.getName());
    }

    private static Path getHistoryFile(String kind, String name) {
        // Not in the save or map itself, so that sharing one doesn't share what was typed in it.
        return Minecraft.getWorkingDirectory().toPath().resolve("chat_history", kind, name + ".txt");
    }

    /** Deletes the history of a save, for a new save that gets the folder name of a deleted one. */
    public static void deleteSaveHistory(File saveDir)
        throws IOException {
        ChatHistory.delete(getHistoryFile(SAVE_HISTORY_DIR, saveDir.getName()));
    }

    public @Override void init() {
        Keyboard.enableRepeatEvents(true);

        int chatH = 16;
        int barOffset = 32; // TODO: drive value from InGameHud
        var border = new IntBorder(2);

        var rect = new IntRect(0, this.height - chatH - barOffset, this.width, chatH).shrink(border);
        if (this.messageBox == null) {
            this.messageBox = new AC_EditBox(rect, "");
            this.messageBox.setActive(true);

            this.messageBox.setBoxBackColor(Rgba.withAlpha(this.messageBox.getBoxBackColor(), 100));
            this.messageBox.setBoxBorderColor(Rgba.withAlpha(this.messageBox.getBoxBorderColor(), 100));
        }
        else {
            this.messageBox.setRect(rect);
        }
    }

    public @Override void removed() {
        Keyboard.enableRepeatEvents(false);
    }

    public @Override void tick() {
        this.messageBox.setActive(true);
        this.messageBox.tick();
    }

    protected void submitMessage() {
        String text = this.messageBox.getValue().trim();
        try {
            this.history.add(text);
        }
        catch (IOException ex) {
            ACMod.LOGGER.error("Failed to save a line of chat history.", ex);
        }
        if (text.isEmpty()) {
            return;
        }

        if (!this.minecraft.isCommand(text)) {
            this.minecraft.player.chat(text);
        }
    }

    protected @Override void keyPressed(char eventCharacter, int eventKey) {
        if (this.messageBox.getTickCount() < 1) {
            // Skip first frame since it includes the key that opened chat.
            return;
        }

        if (eventKey == Keyboard.KEY_ESCAPE) {
            this.minecraft.setScreen(null);
        }
        else if (eventKey == Keyboard.KEY_RETURN) {
            this.minecraft.setScreen(null);
            this.submitMessage();
        }
        else if (eventKey == Keyboard.KEY_TAB) {

        }
        else {
            if (eventKey == Keyboard.KEY_UP || eventKey == Keyboard.KEY_DOWN) {
                String line = eventKey == Keyboard.KEY_UP
                    ? this.history.older(this.messageBox.getValue())
                    : this.history.newer();
                if (line == null) {
                    return;
                }
                // Appending to the emptied box leaves the caret at the end.
                this.messageBox.setValue("");
                this.messageBox.append(line);
            }
            else {
                this.messageBox.charTyped(eventCharacter, eventKey);
            }

            var message = this.messageBox.getValueSpan();
            String cmdPrompt = ServerCommandSource.COMMAND_PROMPT;
            if (StringUtil.startsWith(message, cmdPrompt) && !StringUtil.startsWith(message, JS_PROMPT)) {
                var exPlayer = (ExAbstractClientPlayerEntity) this.player;
                var dispatcher = exPlayer.getCommandDispatcher();

                var reader = new StringReader(message.subSequence(cmdPrompt.length(), message.length()).toString());
                var parsed = dispatcher.parse(reader, exPlayer.createCommandSource());
                int cursor = Math.max(0, this.messageBox.getSelectionOrFull().end() - cmdPrompt.length());
                this.suggestionFuture = dispatcher.getCompletionSuggestions(parsed, cursor);
            }
            else if (StringUtil.startsWith(message, JS_PROMPT)) {
                var script = ((ExWorld) this.player.level).getScript();
                var src = message.subSequence(JS_PROMPT.length(), message.length()).toString();
                int cursor = Math.max(0, this.messageBox.getSelectionOrFull().end() - JS_PROMPT.length());

                // TODO: use futures properly...
                var eval = new Evaluator(); // TODO: store as field
                AstRoot root = eval.parseAst(src, "<cmd_suggest>", 0);
                if (root != null) {
                    Stream<CodeSuggestion> keys = Evaluator.suggestAtCursor(
                        script.getContext(),
                        script.globalScope,
                        root,
                        new StringRange(cursor, cursor)
                    );

                    this.suggestionFuture = CompletableFuture.completedFuture(
                        Evaluator.wrap(keys
                        .map(k -> (Suggestion) k)
                        .sorted()
                        .toList()));
                }
            }
            else {
                this.suggestionFuture = null;
            }
        }
    }

    public @Override void render(int mouseX, int mouseY, float a) {
        /*
        this.fill(2, this.height - 14, this.width - 2, this.height - 2, Integer.MIN_VALUE);
        this.drawString(
            this.font,
            "> " + this.message + (this.frame / 6 % 2 == 0 ? "_" : ""),
            4,
            this.height - 12,
            14737632
        );
        */
        this.messageBox.render(this.font);

        if (this.suggestionFuture != null && this.suggestionFuture.isDone()) {
            Suggestions suggestions = this.suggestionFuture.join();
            if (suggestions.isEmpty()) {

            }
            else {
                List<Suggestion> list = suggestions.getList();

                IntRect rect = this.messageBox.getValueRenderRect(this.font);

                var ts = Tesselator.instance;
                var state = ((ExTextRenderer) font).createState();

                var bgRect = rect.expand(new IntBorder(0, 100, list.size() * 10 + 2, -12));

                DrawUtil.beginFill(ts);
                DrawUtil.fillRect(ts, bgRect.expand(new IntBorder(1)).asFloat(), Rgba.withAlpha(Rgba.BLACK, 236));
                DrawUtil.endFill(ts);

                state.setColor(Rgba.fromRgb8(0xe0, 0xe0, 0xe0));
                state.setShadowToColor();

                var df = new DecimalFormat();
                df.setMinimumFractionDigits(1);
                df.setMaximumFractionDigits(3);

                state.begin(ts);
                for (int i = 0; i < list.size(); i++) {
                    Suggestion sugg = list.get(list.size() - i - 1);
                    int ty = rect.top() - i * 10 - 12;
                    state.drawText(sugg.getText(), rect.x, ty);

                    if (sugg instanceof CodeSuggestion codeSugg) {
                        state.drawText(codeSugg.value().getString(), bgRect.right() + 2, ty);

                        // TODO: render score in some kind of dev/debug mode?
                        // state.drawText(df.format(codeSugg.getScore()), bgRect.right() + 2, ty);
                    }
                }
                state.end();
            }
        }

        super.render(mouseX, mouseY, a);
    }

    protected @Override void mouseClicked(int mouseX, int mouseY, int button) {
        if (button == 0) {
            String name = this.minecraft.gui.selectedName;
            if (name != null) {
                this.messageBox.append(name);
                return;
            }
        }

        this.messageBox.clicked(mouseX, mouseY, button);

        super.mouseClicked(mouseX, mouseY, button);
    }
}
