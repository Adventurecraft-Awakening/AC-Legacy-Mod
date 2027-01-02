package dev.adventurecraft.awakening.text;

import dev.adventurecraft.awakening.chat.ChatFormat;
import net.minecraft.SharedConstants;

import java.util.regex.Pattern;

/** Rules for text that the player enters. */
public final class TextInput {

    /** How long a line of a sign can be, as in vanilla, but without its {@code §} codes. */
    public static final int MAX_SIGN_LINE = 15;

    private static final Pattern WHITESPACE = Pattern.compile("[\\r\\n\\t]+");

    private TextInput() {
    }

    /**
     * Whether the char can be typed: those of vanilla's font.txt, and {@code §} for format codes.
     * What the font draws is listed in AdventureCraft's font/default.txt instead.
     */
    public static boolean isAllowed(char ch) {
        return ch == ChatFormat.CODE_PREFIX || isAllowedByVanilla(ch);
    }

    /** Whether vanilla's font.txt has the char. Vanilla servers disconnect players who send any other in chat. */
    public static boolean isAllowedByVanilla(int ch) {
        return SharedConstants.acceptableLetters.indexOf(ch) >= 0;
    }

    /** Puts a space in place of line breaks and tabs, and an underscore in place of each other char that vanilla servers refuse. */
    public static String toVanillaChat(CharSequence text) {
        var result = new StringBuilder(text.length());
        WHITESPACE.matcher(text).replaceAll(" ").codePoints()
            .forEach(ch -> result.appendCodePoint(isAllowedByVanilla(ch) ? ch : '_'));
        return result.toString();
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
