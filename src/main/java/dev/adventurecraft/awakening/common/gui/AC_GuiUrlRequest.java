package dev.adventurecraft.awakening.common.gui;

import dev.adventurecraft.awakening.ACMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.OptionButton;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.LWJGLException;
import org.lwjgl.Sys;

public class AC_GuiUrlRequest extends Screen {
    private String url;
    private String msg;

    public AC_GuiUrlRequest(String var1) {
        this(var1, "The map wants you to goto");
    }

    public AC_GuiUrlRequest(String var1, String var2) {
        this.url = var1;
        this.msg = var2;
    }

    public void tick() {
    }

    public void init() {
        this.buttons.add(new OptionButton(0, this.width / 2 - 75, this.height / 2 + 10, "Open URL"));
        this.buttons.add(new OptionButton(1, this.width / 2 - 75, this.height / 2 + 32, "Don't Open"));
    }

    protected void buttonClicked(Button var1) {
        if (var1.id == 0) {
            if (!isWebUrl(this.url)) {
                ACMod.LOGGER.warn("Refusing to open \"{}\": only http and https URLs are allowed.", this.url);
            } else {
                try {
                    Sys.openUrlOrThrow(this.url);
                } catch (LWJGLException e) {
                    ACMod.LOGGER.warn(e.getMessage());
                }
            }
        }

        this.minecraft.setScreen(null);
    }

    private static boolean isWebUrl(String url) {
        return url.regionMatches(true, 0, "http://", 0, 7) || url.regionMatches(true, 0, "https://", 0, 8);
    }

    public void render(int mouseX, int mouseY, float tick) {
        this.fill(0, 0, this.width, this.height, Integer.MIN_VALUE);
        this.drawString(this.font, this.msg, this.width / 2 - this.font.width(this.msg) / 2, this.height / 2 - 15, 0xE0E0E0);
        this.drawString(this.font, this.url, this.width / 2 - this.font.width(this.url) / 2, this.height / 2, 0x6699EE);
        super.render(mouseX, mouseY, tick);
    }

    public static void showUI(String var0) {
        Minecraft.instance.setScreen(new AC_GuiUrlRequest(var0));
    }

    public static void showUI(String var0, String var1) {
        Minecraft.instance.setScreen(new AC_GuiUrlRequest(var0, var1));
    }

    public boolean isPauseScreen() {
        return true;
    }
}
