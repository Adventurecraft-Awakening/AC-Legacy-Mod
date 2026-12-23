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
}
