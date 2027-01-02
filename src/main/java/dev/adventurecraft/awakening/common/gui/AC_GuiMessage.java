package dev.adventurecraft.awakening.common.gui;

import dev.adventurecraft.awakening.client.gui.ListScreen;
import dev.adventurecraft.awakening.client.gui.SoundPicker;
import dev.adventurecraft.awakening.client.gui.components.AC_EditBox;
import dev.adventurecraft.awakening.client.gui.components.IconButton;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.tile.entity.AC_TileEntityMessage;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import org.lwjgl.input.Keyboard;

public class AC_GuiMessage extends ListScreen {

    private static final String MESSAGE_LABEL = "Message:";

    private AC_TileEntityMessage msg;
    private AC_EditBox messageBox;
    private SoundPicker soundPicker;
    private Button clearSoundButton;

    public AC_GuiMessage(AC_TileEntityMessage msg) {
        this.msg = msg;
    }

    public void init() {
        super.init();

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

        var sounds = ((ExWorld) this.msg.level).getSoundList();
        this.soundPicker = new SoundPicker(this, this.getRightHalf(20), "sound", sounds) {
            protected @Override void onPicked() {
                setSound(this.getPickedKey());
            }
        };
        this.soundPicker.setPickedKey(this.msg.sound);
        this.addList(this.soundPicker);
        this.clearSoundButton = this.soundPicker.addButton(IconButton.CLEAR, "filePicker.clearSound");
    }

    @Override
    protected void buttonClicked(Button button) {
        if (this.clickListButton(button)) {
            return;
        }

        if (button == this.clearSoundButton) {
            this.soundPicker.pickNone();
        }
    }

    private void setSound(String sound) {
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
        super.tick();
        this.focusMessage();
        this.messageBox.tick();
    }

    /** Keeps the message focused unless searching, as Enter and clicks on buttons would otherwise unfocus it. */
    private void focusMessage() {
        this.messageBox.setActive(!this.isSearching());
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
        this.focusMessage();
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
