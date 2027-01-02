package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.text.LineBreaker;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;

/** Shows the whole texts of the list entry under the mouse, once the mouse has been still for a while. */
public final class ListTooltip extends GuiComponent {

    private static final int HOVER_DELAY = 500;

    private int lastMouseX;
    private int lastMouseY;
    private long mouseStillTime;

    /** Call in each frame, as this is what notices that the mouse moves. */
    public boolean isVisible(int mouseX, int mouseY) {
        long time = System.currentTimeMillis();
        if (Math.abs(mouseX - this.lastMouseX) > 5 || Math.abs(mouseY - this.lastMouseY) > 5) {
            this.lastMouseX = mouseX;
            this.lastMouseY = mouseY;
            this.mouseStillTime = time;
        }
        return time >= this.mouseStillTime + HOVER_DELAY;
    }

    /**
     * @param maxBottom where the tooltip ends at most, such as the end of the list
     * @param items     with some space between them; each can have several lines, and wraps
     */
    public void draw(Screen screen, int x, int width, int mouseY, int maxBottom, String... items) {
        var itemLines = new ArrayList<List<String>>();
        for (String text : items) {
            var layout = TextLayout.of(Node.text(text), StyleSchema.DRAWN);
            itemLines.add(LineBreaker.splitPath(layout, (ExTextRenderer) screen.font, width - 10)
                .stream()
                .map(line -> text.substring(line.start(), line.end()))
                .toList());
        }

        int lineCount = itemLines.stream().mapToInt(List::size).sum();
        int height = 11 * lineCount + 4 * (items.length - 1) + 6;
        int y = Math.min(mouseY + 4, maxBottom - height);
        this.fill(x, y, x + width, y + height, 0xe0000000);
        int lineY = y + 4;
        for (List<String> lines : itemLines) {
            for (String line : lines) {
                screen.font.drawShadow(line, x + 5, lineY, 0xdddddd);
                lineY += 11;
            }
            lineY += 4;
        }
    }
}
