package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.layout.Rect;
import dev.adventurecraft.awakening.util.GLUtil;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.lwjgl.input.Keyboard;

/**
 * Tells the IME where text is being edited, so its candidate window appears next to the caret.
 */
@Environment(EnvType.CLIENT)
public final class TextInputArea {

    /** The area last passed to Keyboard.setTextInputArea, which is only called when it changes. */
    private static int lastX = Integer.MIN_VALUE, lastY, lastWidth, lastHeight, lastCursor;

    private TextInputArea() {
    }

    /**
     * Reports the text being edited. Coordinates are in the current GL model space, as the text
     * is drawn: they are projected through the current modelview and projection matrices and the
     * viewport, so any GUI scale or transform (such as a sign's rotation) applies.
     *
     * @param area   the text field
     * @param caretX the caret's x coordinate
     */
    public static void report(Rect area, double caretX) {
        if (!Keyboard.isCreated()) {
            return;
        }
        // Window pixels with y up from the bottom edge, which is what Keyboard takes.
        Rect box = GLUtil.projectModelViewProj(area);
        Rect toCaret = GLUtil.projectModelViewProj(Rect.fromEdges(area.left(), area.top(), caretX, area.bot()));

        int x = (int) Math.floor(box.left());
        int y = (int) Math.floor(box.top());
        int width = (int) Math.ceil(box.right()) - x;
        int height = (int) Math.ceil(box.bot()) - y;
        int cursor = (int) Math.round(toCaret.right() - toCaret.left());
        if (x == lastX && y == lastY && width == lastWidth && height == lastHeight && cursor == lastCursor) {
            return;
        }
        lastX = x;
        lastY = y;
        lastWidth = width;
        lastHeight = height;
        lastCursor = cursor;
        Keyboard.setTextInputArea(x, y, width, height, cursor);
    }
}
