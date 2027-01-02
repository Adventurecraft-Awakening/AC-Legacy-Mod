package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.client.gui.components.AC_EditBox;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.IntBorder;
import dev.adventurecraft.awakening.layout.IntPoint;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.text.TextInput;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.MultiplayerLocalPlayer;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;

@Environment(EnvType.CLIENT)
public class AC_ChatScreen extends Screen {

    private static final int BOX_HEIGHT = 16;
    /** The hearts and the hotbar. */
    private static final int BAR_HEIGHT = 32; // TODO: drive value from InGameHud
    /** How far the box, and so the end of the messages, is above the bottom of the screen. */
    public static final int TOP_OFFSET = BOX_HEIGHT + ChatSuggestions.RESULT_HEIGHT + BAR_HEIGHT;

    private static final int HISTORY_LIMIT = 1000;
    /** Vanilla servers disconnect players who send a longer message. */
    private static final int SERVER_MAX_LENGTH = 100;

    /** The folders in chat_history for saves, for maps edited without a save, and for servers. */
    private static final String SAVE_HISTORY_DIR = "saves";
    private static final String MAP_HISTORY_DIR = "maps";
    private static final String SERVER_HISTORY_DIR = "servers";

    protected final LocalPlayer player;

    private ChatHistory history;

    protected AC_EditBox messageBox;

    private ChatSuggestions suggestions;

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

        var border = new IntBorder(2);

        var rect = new IntRect(0, this.height - TOP_OFFSET, this.width, BOX_HEIGHT).shrink(border);
        if (this.messageBox == null) {
            this.messageBox = new AC_EditBox(rect, "") {
                protected @Override boolean isAllowed(char ch) {
                    if (AC_ChatScreen.this.suggestions.isOnVanillaServer()) {
                        return TextInput.isAllowedByVanilla(ch);
                    }
                    return ch == '`' || super.isAllowed(ch);
                }

                /** Pasted text, lines from the history, suggestions and names that were clicked. */
                public @Override void append(CharSequence text, int start, int end) {
                    if (AC_ChatScreen.this.suggestions.isOnVanillaServer()) {
                        text = TextInput.toVanillaChat(text.subSequence(start, end));
                        start = 0;
                        end = text.length();
                    }
                    super.append(text, start, end);
                }
            };
            this.messageBox.setActive(true);
            this.suggestions = new ChatSuggestions(this.player, this.messageBox);
            if (this.suggestions.isOnVanillaServer()) {
                this.messageBox.setMaxLength(SERVER_MAX_LENGTH);
            }

            this.messageBox.setBoxBackColor(Rgba.withAlpha(this.messageBox.getBoxBackColor(), 100));
            this.messageBox.setBoxBorderColor(Rgba.withAlpha(this.messageBox.getBoxBorderColor(), 100));
        }
        else {
            this.messageBox.setRect(rect);
        }
    }

    public @Override void removed() {
        Keyboard.enableRepeatEvents(false);
        this.suggestions.close();
    }

    public @Override void tick() {
        this.messageBox.setActive(true);
        this.messageBox.tick();
    }

    protected void submitMessage() {
        this.suggestions.close();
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
            if (!this.suggestions.closeTopmost()) {
                this.leave();
            }
        }
        else if (eventKey == Keyboard.KEY_RETURN) {
            this.minecraft.setScreen(null);
            this.submitMessage();
        }
        else if (eventKey == Keyboard.KEY_TAB) {
            this.suggestions.tab(Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT));
        }
        else if (eventKey == Keyboard.KEY_UP || eventKey == Keyboard.KEY_DOWN) {
            boolean isUp = eventKey == Keyboard.KEY_UP;
            if (!this.suggestions.moveSelection(isUp ? -1 : 1)) {
                this.recallLine(isUp ? this.history.older(this.messageBox.getValue()) : this.history.newer());
            }
        }
        else {
            int version = this.messageBox.getVersion();
            EditSelection selection = this.messageBox.getSelection();
            this.messageBox.charTyped(eventCharacter, eventKey);

            if (this.messageBox.getVersion() != version) {
                this.suggestions.update(ChatSuggestions.Mode.TYPED);
            }
            else if (!Objects.equals(this.messageBox.getSelection(), selection)) {
                this.suggestions.update(ChatSuggestions.Mode.HINT_ONLY);
            }
        }
    }

    /** What Escape does, if it has no list or hint to close. */
    protected void leave() {
        this.minecraft.setScreen(null);
    }

    private void recallLine(@Nullable String line) {
        if (line != null) {
            this.messageBox.replace(0, this.messageBox.getLength(), line);
            // Without the list, so that Up and Down go on through the history.
            this.suggestions.close();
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

        this.suggestions.render(this.font, this.width, new IntPoint(mouseX, mouseY));

        super.render(mouseX, mouseY, a);
    }

    public @Override void mouseEvent() {
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int x = Mouse.getEventX() * this.width / this.minecraft.width;
            int y = this.height - Mouse.getEventY() * this.height / this.minecraft.height - 1;
            if (this.suggestions.scroll(new IntPoint(x, y), -Integer.signum(wheel))) {
                return;
            }
        }
        super.mouseEvent();
    }

    protected @Override void mouseClicked(int mouseX, int mouseY, int button) {
        if (button == 0) {
            if (this.suggestions.click(new IntPoint(mouseX, mouseY))) {
                return;
            }
            String name = this.minecraft.gui.selectedName;
            if (name != null) {
                this.messageBox.append(name);
                this.suggestions.update(ChatSuggestions.Mode.HINT_ONLY);
                return;
            }
        }

        this.messageBox.clicked(mouseX, mouseY, button);

        super.mouseClicked(mouseX, mouseY, button);
    }
}
