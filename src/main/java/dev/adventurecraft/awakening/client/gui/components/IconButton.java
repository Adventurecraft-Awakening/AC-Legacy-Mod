package dev.adventurecraft.awakening.client.gui.components;

import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;

/** A button with a white icon of {@code gui/editor.png}, drawn in the colors of button text. */
public class IconButton extends TooltipButton {

    // Columns in the texture.
    public static final int RELOAD = 0;
    public static final int CLEAR = 1;

    private static final int ICON_SIZE = 16;

    private final int icon;
    private final Runnable onClick;

    public IconButton(int id, int x, int y, int size, int icon, String tooltipKey, Runnable onClick) {
        super(id, x, y, size, size, "", tooltipKey);
        this.icon = icon;
        this.onClick = onClick;
    }

    public void click() {
        this.onClick.run();
    }

    @Override
    public void render(Minecraft client, int mouseX, int mouseY) {
        super.render(client, mouseX, mouseY);

        client.textures.bind(client.textures.loadTexture("/gui/editor.png"));
        int x = this.x + (this.width - ICON_SIZE) / 2;
        int y = this.y + (this.height - ICON_SIZE) / 2;
        int color = this.isMouseOver(client, mouseX, mouseY) ? 0xffffa0 : 0xe0e0e0;
        this.renderIcon(x + 1, y + 1, (color & 0xfcfcfc) >> 2); // The shadow, as dark as that of text.
        this.renderIcon(x, y, color);
        GL11.glColor4f(1, 1, 1, 1);
    }

    private void renderIcon(int x, int y, int rgb) {
        GL11.glColor4f((rgb >> 16 & 0xff) / 255f, (rgb >> 8 & 0xff) / 255f, (rgb & 0xff) / 255f, 1);
        this.blit(x, y, this.icon * ICON_SIZE, 0, ICON_SIZE, ICON_SIZE);
    }
}
