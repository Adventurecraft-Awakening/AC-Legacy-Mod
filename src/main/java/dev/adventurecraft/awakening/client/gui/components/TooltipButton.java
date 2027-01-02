package dev.adventurecraft.awakening.client.gui.components;

import net.minecraft.client.gui.components.Button;
import net.minecraft.locale.I18n;

/** A button with a tooltip, which the screen has to draw after all buttons. */
public class TooltipButton extends Button {

    public final String tooltip;

    /** @param tooltipKey of the text in the lang file */
    public TooltipButton(int id, int x, int y, int width, int height, String message, String tooltipKey) {
        super(id, x, y, width, height, message);
        this.tooltip = I18n.getInstance().get(tooltipKey);
    }
}
