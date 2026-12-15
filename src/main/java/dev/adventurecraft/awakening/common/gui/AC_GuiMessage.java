package dev.adventurecraft.awakening.common.gui;

import dev.adventurecraft.awakening.client.gui.components.AC_EditBox;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.tile.entity.AC_TileEntityMessage;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;

public class AC_GuiMessage extends Screen {

    private static final String MESSAGE_LABEL = "Message:";

    private AC_TileEntityMessage msg;
    private int page;
    private AC_EditBox messageBox;

    public AC_GuiMessage(AC_TileEntityMessage msg) {
        this.msg = msg;
    }

    public void init() {
        Keyboard.enableRepeatEvents(true);

        int boxX = 4 + this.font.width(MESSAGE_LABEL) + 4;
        var rect = new IntRect(boxX, 2, this.width - boxX - 4, 16);
        if (this.messageBox == null) {
            this.messageBox = new AC_EditBox(rect, this.msg.message);
            this.messageBox.setActive(true);
        }
        else {
            this.messageBox.setRect(rect);
        }

        ArrayList<String> soundList = ((ExWorld) msg.level).getSoundList();

        int soundsPerPage = 3 * ((this.height - 60) / 20);
        for (int i = 0; i + soundsPerPage * this.page - 1 < soundList.size() && i < soundsPerPage; ++i) {
            String name = "None";
            if (i != 0 || this.page != 0) {
                name = soundList.get(i + soundsPerPage * this.page - 1);
            }

            int x = 4 + i % 3 * this.width / 3;
            int y = 60 + i / 3 * 20;
            int w = (this.width - 16) / 3;

            var button = new Button(i, x, y, w, 18, name);
            this.buttons.add(button);
        }

        int pageCount = soundList.size() / soundsPerPage + 1;
        for (int i = 0; i < pageCount; ++i) {
            var button = new Button(100 + i, 4 + i * 50, 40, 46, 18, String.format("Page %d", i + 1));
            this.buttons.add(button);
        }
    }

    @Override
    protected void buttonClicked(Button button) {
        String sound = this.msg.sound;
        if (button.id == 0 && this.page == 0) {
            sound = "";
        } else if (button.id < 100) {
            int soundId = 3 * ((this.height - 60) / 20);
            sound = ((ExWorld) msg.level).getSoundList().get(button.id - 1 + soundId * this.page);
        } else {
            this.page = button.id - 100;
            this.buttons.clear();
            this.init();
        }

        if (!this.msg.sound.equals(sound)) {
            this.msg.sound = sound;
            this.msg.setChanged();
        }
    }

    @Override
    public void removed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void tick() {
        // The only text field: keep it focused (Enter would otherwise unfocus it).
        this.messageBox.setActive(true);
        this.messageBox.tick();
    }

    @Override
    protected void keyPressed(char ch, int key) {
        super.keyPressed(ch, key);

        this.messageBox.charTyped(ch, key);
        String message = this.messageBox.getValue();
        if (!this.msg.message.equals(message)) {
            this.msg.message = message;
            this.msg.setChanged();
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        super.mouseClicked(mouseX, mouseY, button);
        this.messageBox.clicked(mouseX, mouseY, button);
        this.messageBox.setActive(true); // clicking a button must not unfocus the only text field
    }

    public void render(int mouseX, int mouseY, float deltaTime) {
        this.renderBackground();

        int color = 14737632;
        this.drawString(this.font, MESSAGE_LABEL, 4, 6, color);
        this.messageBox.render(this.font);

        if (!this.msg.sound.isEmpty()) {
            this.drawString(this.font, String.format("Sound: %s", this.msg.sound), 4, 24, color);
        } else {
            this.drawString(this.font, "Sound: None", 4, 24, color);
        }

        super.render(mouseX, mouseY, deltaTime);
    }

    public static void showUI(AC_TileEntityMessage entity) {
        Minecraft.instance.setScreen(new AC_GuiMessage(entity));
    }
}
