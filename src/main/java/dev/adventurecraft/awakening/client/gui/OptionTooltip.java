package dev.adventurecraft.awakening.client.gui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;

import javax.annotation.Nullable;
import java.util.List;

/** Describes the option under the mouse, once the mouse has been still for a while. */
public final class OptionTooltip {

    private static final int HOVER_DELAY = 700;

    private int lastMouseX = 0;
    private int lastMouseY = 0;
    private long mouseStillTime = 0L;

    public <S extends Screen & OptionTooltipProvider> void render(S screen, int mouseX, int mouseY) {
        if (Math.abs(mouseX - this.lastMouseX) > 5 || Math.abs(mouseY - this.lastMouseY) > 5) {
            this.lastMouseX = mouseX;
            this.lastMouseY = mouseY;
            this.mouseStillTime = System.currentTimeMillis();
            return;
        }

        if (System.currentTimeMillis() >= this.mouseStillTime + HOVER_DELAY) {
            draw(screen, mouseX, mouseY);
        }
    }

    private static <S extends Screen & OptionTooltipProvider> void draw(S screen, int mouseX, int mouseY) {
        int x = screen.width / 2 - 150;
        int y = screen.height / 6 - 5;
        if (mouseY <= y + 98) {
            y += 105;
        }

        int xEnd = x + 150 + 150;
        int yEnd = y + 84 + 10;
        Button button = getSelectedButton(screen.buttons, mouseX, mouseY);
        if (button == null) {
            return;
        }

        List<String> tooltipLines = screen.getTooltipLines(button);
        if (tooltipLines == null) {
            return;
        }

        screen.fillGradient(x, y, xEnd, yEnd, -536870912, -536870912);

        for (int lineIndex = 0; lineIndex < tooltipLines.size(); ++lineIndex) {
            String line = tooltipLines.get(lineIndex);
            screen.font.drawShadow(line, x + 5, y + 5 + lineIndex * 11, 14540253);
        }
    }

    private static @Nullable Button getSelectedButton(List<Button> buttons, int x, int y) {
        for (Button button : buttons) {
            boolean hit = x >= button.x &&
                y >= button.y &&
                x < button.x + button.width &&
                y < button.y + button.height;

            if (hit) {
                return button;
            }
        }
        return null;
    }
}
