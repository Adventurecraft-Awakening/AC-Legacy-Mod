package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.client.gui.components.IconButton;
import dev.adventurecraft.awakening.client.gui.components.TooltipButton;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.IntPoint;
import dev.adventurecraft.awakening.layout.IntRect;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.List;

/** A screen that can have any number of {@link ListWidget}s, such as file pickers, and passes its input on to them. */
public abstract class ListScreen extends Screen {

    private List<ListWidget<?>> lists = List.of();

    /** Removes the lists, as screens also call this to change pages. */
    @Override
    public void init() {
        this.lists = new ArrayList<>(); // Not cleared, as a list may be what calls this.
    }

    /** The right half of the screen, from a height down to the bottom. */
    protected IntRect getRightHalf(int y) {
        int x = this.width / 2;
        return new IntRect(x, y, this.width - x, this.height - y);
    }

    protected void addList(ListWidget<?> list) {
        this.lists.add(list);
    }

    /** Whether the search of a list takes the keys. */
    protected boolean isSearching() {
        return this.lists.stream().anyMatch(ListWidget::isSearching);
    }

    /** Whether the button is part of a list, so that the screen must ignore it. */
    protected boolean clickListButton(Button button) {
        if (button instanceof IconButton iconButton) {
            iconButton.click();
            return true;
        }
        return this.lists.stream().anyMatch(list -> list.buttonClicked(button));
    }

    @Override
    public void mouseEvent() {
        super.mouseEvent();
        int x = Mouse.getEventX() * this.width / this.minecraft.width;
        int y = this.height - Mouse.getEventY() * this.height / this.minecraft.height - 1;
        for (ListWidget<?> list : this.lists) {
            if (list.getLayoutRect().contains(new IntPoint(x, y))) {
                list.onMouseEvent();
            }
        }
    }

    @Override
    protected void keyPressed(char codepoint, int key) {
        super.keyPressed(codepoint, key);
        for (ListWidget<?> list : this.lists) {
            list.charTyped(codepoint, key);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        super.mouseClicked(mouseX, mouseY, button);
        for (ListWidget<?> list : this.lists) {
            list.clicked(new IntPoint(mouseX, mouseY), button);
        }
    }

    @Override
    public void tick() {
        for (ListWidget<?> list : this.lists) {
            list.tick();
        }
    }

    @Override
    public void render(int mouseX, int mouseY, float tickTime) {
        for (ListWidget<?> list : this.lists) {
            list.render(new IntPoint(mouseX, mouseY), tickTime);
        }
        super.render(mouseX, mouseY, tickTime);
        for (ListWidget<?> list : this.lists) {
            list.renderHoverTooltipUnderMouse(new IntPoint(mouseX, mouseY));
        }
        this.renderButtonTooltip(mouseX, mouseY);
    }

    private void renderButtonTooltip(int mouseX, int mouseY) {
        for (Button button : (List<Button>) this.buttons) {
            if (button instanceof TooltipButton withTooltip && button.isMouseOver(this.minecraft, mouseX, mouseY)) {
                int width = this.font.width(withTooltip.tooltip) + 8;
                int x = Math.min(mouseX + 8, this.width - width);
                int y = mouseY + 12;
                this.fill(x, y, x + width, y + 14, 0xe0000000);
                this.font.drawShadow(withTooltip.tooltip, x + 4, y + 3, Rgba.WHITE);
            }
        }
    }
}
