package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.chat.ChatFormat;
import net.minecraft.SharedConstants;

/** Rules for text that the player enters. */
public final class TextInput {

    private TextInput() {
    }

    /**
     * Whether the char can be typed: those of vanilla's font.txt, and {@code §} for format codes.
     * font.txt can't list {@code §} itself, since the position of a char there picks its glyph.
     */
    public static boolean isAllowed(char ch) {
        return ch == ChatFormat.CODE_PREFIX || SharedConstants.acceptableLetters.indexOf(ch) >= 0;
    }

    /**
     * Appends text to the line at the index, moving down a line at each line break. Drops chars that
     * can't be typed, those past the maximum length of a line, and lines past the last.
     *
     * @return the index of the last line reached
     */
    public static int paste(String[] lines, int index, int maxLength, String text) {
        String[] parts = text.split("\\R");
        int count = Math.min(parts.length, lines.length - index);
        for (int i = 0; i < count; i++) {
            var line = new StringBuilder(lines[index + i]);
            String part = parts[i];
            for (int j = 0; j < part.length() && line.length() < maxLength; j++) {
                if (isAllowed(part.charAt(j))) {
                    line.append(part.charAt(j));
                }
            }
            lines[index + i] = line.toString();
        }
        return index + Math.max(count - 1, 0);
    }
}
