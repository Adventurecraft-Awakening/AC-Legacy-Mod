package dev.adventurecraft.awakening.client.gui.components;

import dev.adventurecraft.awakening.chat.ChatFormat;
import dev.adventurecraft.awakening.client.gui.EditSelection;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.text.TextInput;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.lwjgl.input.Keyboard;

import java.util.Arrays;
import java.util.stream.Collectors;

/** Edits all lines of a sign as one text. SignRenderer draws it, on the sign. */
@Environment(EnvType.CLIENT)
public class SignBox extends AC_EditBox {

    private final String[] messages;
    private final String[] oldMessages;
    private final boolean isOnServer;

    /** @param messages the lines of the sign, which get each change */
    public SignBox(String[] messages, boolean isOnServer) {
        // Without the empty lines at the end, which would leave no room for new ones.
        super(IntRect.zero, joinLines(messages));
        this.messages = messages;
        this.oldMessages = messages.clone();
        this.isOnServer = isOnServer;
        this.setActive(true);
    }

    /** Text from elsewhere, such as an editor of saves, can have line breaks inside of a line. */
    private static String joinLines(String[] messages) {
        return Arrays.stream(messages)
            .map(message -> message.replace('\n', ' '))
            .collect(Collectors.joining("\n"))
            .replaceAll("\n+$", "");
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

    /** Gives the sign the text that it had before. */
    public void discard() {
        System.arraycopy(this.oldMessages, 0, this.messages, 0, this.messages.length);
    }

    // TODO: tell servers with AdventureCraft apart. Vanilla ones replace lines with a § or more than 15 chars by "!?".
    protected @Override boolean isAllowed(char ch) {
        return super.isAllowed(ch) && !(this.isOnServer && ch == ChatFormat.CODE_PREFIX);
    }

    /** Text from elsewhere, such as scripts, can be too long. Edits may shorten it, but not add to what is too much. */
    protected @Override boolean accepts(CharSequence newValue) {
        String[] lines = newValue.toString().split("\n", -1);
        return lines.length <= this.messages.length
            && this.excess(lines) <= this.excess(this.getValue().split("\n", -1));
    }

    /** How many chars the lines have past their limit. */
    private int excess(String[] lines) {
        int excess = 0;
        for (String line : lines) {
            int length = this.isOnServer ? line.length() : TextInput.lengthWithoutCodes(line);
            excess += Math.max(0, length - TextInput.MAX_SIGN_LINE);
        }
        return excess;
    }

    /** Leaves out chars that can't be typed, the rest of a line once it is full, and lines past the last. */
    public @Override void append(CharSequence text, int start, int end) {
        String[] lines = text.subSequence(start, end).toString().split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            // Break first, as the text after the caret then no longer takes up room in this line.
            boolean isBroken = i < lines.length - 1 && this.insert("\n");
            if (isBroken) {
                this.moveCaret(-1);
            }
            for (char ch : lines[i].toCharArray()) {
                if (this.isAllowed(ch) && !this.insert(String.valueOf(ch))) {
                    break;
                }
            }
            if (!isBroken) {
                return;
            }
            this.moveCaret(1);
        }
    }

    private void moveCaret(int amount) {
        this.expandSelection(new EditSelection(this.getSelectionOrFull().end() + amount), 0);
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
