package dev.adventurecraft.awakening.common;

import dev.adventurecraft.awakening.ACMod;
import org.lwjgl.sdl.SDLClipboard;
import org.lwjgl.sdl.SDLError;

public class ClipboardHandler {

    public static String getClipboard() {
        // SDL gives "" both for an empty clipboard and on failure, but only a failure sets an
        // error, so clear it first. The binding frees SDL's copy of the text.
        SDLError.SDL_ClearError();
        String text = SDLClipboard.SDL_GetClipboardText();
        if (text == null || text.isEmpty()) {
            String error = SDLError.SDL_GetError();
            if (error != null && !error.isEmpty()) {
                ACMod.LOGGER.warn("Failed to read clipboard contents: {}", error);
            }
            return "";
        }
        return text;
    }

    public static void setClipboard(String text) {
        if (!SDLClipboard.SDL_SetClipboardText(text)) {
            ACMod.LOGGER.warn("Failed to set clipboard contents: {}", SDLError.SDL_GetError());
        }
    }
}
