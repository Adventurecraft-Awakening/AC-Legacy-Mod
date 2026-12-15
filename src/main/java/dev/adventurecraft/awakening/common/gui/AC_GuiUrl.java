package dev.adventurecraft.awakening.common.gui;

import dev.adventurecraft.awakening.client.gui.components.AC_EditBox;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.tile.entity.AC_TileEntityUrl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.input.Keyboard;

public class AC_GuiUrl extends Screen {
    private static final String URL_LABEL = "Url:";

    private AC_TileEntityUrl msg;
    private AC_EditBox urlBox;

    public AC_GuiUrl(AC_TileEntityUrl var2) {
        this.msg = var2;
    }

    public void init() {
        Keyboard.enableRepeatEvents(true);

        int boxX = 4 + this.font.width(URL_LABEL) + 4;
        var rect = new IntRect(boxX, 2, this.width - boxX - 4, 16);
        if (this.urlBox == null) {
            this.urlBox = new AC_EditBox(rect, this.msg.url);
            this.urlBox.setActive(true);
            this.urlBox.setActiveTextColor(Rgba.fromRgb8(0x00, 0xaa, 0xaa)); // as the old "§3" colour code
        }
        else {
            this.urlBox.setRect(rect);
        }
    }

    @Override
    public void removed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void tick() {
        // The only text field: keep it focused (Enter would otherwise unfocus it).
        this.urlBox.setActive(true);
        this.urlBox.tick();
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        super.mouseClicked(mouseX, mouseY, button);
        this.urlBox.clicked(mouseX, mouseY, button);
        this.urlBox.setActive(true); // clicking a button must not unfocus the only text field
    }

    protected void buttonClicked(Button var1) {
    }

    protected void keyPressed(char ch, int key) {
        super.keyPressed(ch, key);

        // AC_EditBox handles editing, including Ctrl/Cmd+V.
        this.urlBox.charTyped(ch, key);
        String url = this.urlBox.getValue();
        if (!this.msg.url.equals(url)) {
            this.msg.url = url;
            this.msg.setChanged();
        }
    }

    public void render(int mouseX, int mouseY, float tick) {
        this.renderBackground();
        this.drawString(this.font, URL_LABEL, 4, 6, 14737632);
        this.urlBox.render(this.font);
        super.render(mouseX, mouseY, tick);
    }

    public static void showUI(AC_TileEntityUrl entity) {
        Minecraft.instance.setScreen(new AC_GuiUrl(entity));
    }
}
