package dev.adventurecraft.awakening.client.gui.components;

import dev.adventurecraft.awakening.chat.ChatFormat;
import dev.adventurecraft.awakening.client.gui.EditSelection;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.text.TextInput;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.lwjgl.input.Keyboard;

/** Edits all lines of a sign as one text. SignRenderer draws it, on the sign. */
@Environment(EnvType.CLIENT)
public class SignBox extends AC_EditBox {

    private final String[] messages;
    private final boolean isOnServer;

    /** @param messages the lines of the sign, which get each change */
    public SignBox(String[] messages, boolean isOnServer) {
        // Without the empty lines at the end, which would leave no room for new ones.
        super(IntRect.zero, String.join("\n", messages).replaceAll("\n+$", ""));
        this.messages = messages;
        this.isOnServer = isOnServer;
        this.setActive(true);
    }

    protected @Override void onValueChanged() {
        super.onValueChanged();
        this.updateSign();
    }

    /** Gives the sign the text of the box, also after a server sent the sign again. */
    public void updateSign() {
        String[] lines = this.getValue().split("\n", -1);
        for (int i = 0; i < this.messages.length; i++) {
            this.messages[i] = i < lines.length ? lines[i] : "";
        }
    }

    // TODO: tell servers with AdventureCraft apart. Vanilla ones replace lines with a § or more than 15 chars by "!?".
    protected @Override boolean isAllowed(char ch) {
        return super.isAllowed(ch) && !(this.isOnServer && ch == ChatFormat.CODE_PREFIX);
    }

    /** Text from elsewhere, such as scripts, can be too long. It can be edited as long as it doesn't get longer. */
    protected @Override boolean accepts(CharSequence newValue) {
        String[] lines = newValue.toString().split("\n", -1);
        String[] oldLines = this.getValue().split("\n", -1);
        return lines.length <= Math.max(this.messages.length, oldLines.length)
            && this.longest(lines) <= Math.max(TextInput.MAX_SIGN_LINE, this.longest(oldLines));
    }

    private int longest(String[] lines) {
        int longest = 0;
        for (String line : lines) {
            longest = Math.max(longest, this.isOnServer ? line.length() : TextInput.lengthWithoutCodes(line));
        }
        return longest;
    }

    /** Leaves out chars that can't be typed, the rest of a line once it is full, and lines past the last. */
    public @Override void append(CharSequence text, int start, int end) {
        boolean isFull = false;
        for (int i = start; i < end; i++) {
            char ch = text.charAt(i);
            if (ch == '\n') {
                if (!this.insert("\n")) {
                    return;
                }
                isFull = false;
            }
            else if (!isFull && this.isAllowed(ch)) {
                isFull = !this.insert(String.valueOf(ch));
            }
        }
    }

    public @Override void charTyped(char codePoint, int key) {
        if (key == Keyboard.KEY_DOWN && this.getValue().indexOf('\n', this.getSelectionOrFull().end()) == -1) {
            // As in vanilla, Down reaches the empty lines below the text.
            this.expandSelection(new EditSelection(this.getLength()), 0);
            this.insert("\n");
            return;
        }
        super.charTyped(codePoint, key);
    }

    /** Enter starts a line, or goes to the next one if all are used. */
    protected @Override void onSubmit() {
        if (!this.insert("\n")) {
            this.charTyped('\0', Keyboard.KEY_DOWN);
        }
    }
}
