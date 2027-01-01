package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.chat.ChatFormat;
import net.minecraft.SharedConstants;

/** Rules for text that the player enters. */
public final class TextInput {

    /** How long a line of a sign can be, as in vanilla, but without its {@code §} codes. */
    public static final int MAX_SIGN_LINE = 15;

    private TextInput() {
    }

    /**
     * Whether the char can be typed: those of vanilla's font.txt, and {@code §} for format codes.
     * What the font draws is listed in AdventureCraft's font/default.txt instead.
     */
    public static boolean isAllowed(char ch) {
        return ch == ChatFormat.CODE_PREFIX || SharedConstants.acceptableLetters.indexOf(ch) >= 0;
    }

    /** The length without {@code §} codes. A {@code §} at the end isn't counted either, so that its code can follow. */
    public static int lengthWithoutCodes(CharSequence text) {
        int length = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == ChatFormat.CODE_PREFIX) {
                i++; // Skip the char of the code.
            }
            else {
                length++;
            }
        }
        return length;
    }

    /** Cuts text that is longer than the maximum, as measured by {@link #lengthWithoutCodes}. */
    public static String cutWithoutCodes(String text, int maxLength) {
        int end = text.length();
        while (lengthWithoutCodes(text.substring(0, end)) > maxLength) {
            end--;
        }
        return text.substring(0, end);
    }
}
