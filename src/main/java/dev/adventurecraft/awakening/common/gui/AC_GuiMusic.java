package dev.adventurecraft.awakening.common.gui;

import dev.adventurecraft.awakening.client.gui.ListScreen;
import dev.adventurecraft.awakening.client.gui.SoundPicker;
import dev.adventurecraft.awakening.tile.entity.AC_TileEntityMusic;
import dev.adventurecraft.awakening.common.GuiSlider2;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.level.Level;

import java.util.List;

public class AC_GuiMusic extends ListScreen {

    private Level world;
    private AC_TileEntityMusic music;
    private GuiSlider2 fadeOut;
    private GuiSlider2 fadeIn;

    public AC_GuiMusic(Level world, AC_TileEntityMusic entity) {
        this.world = world;
        this.music = entity;
    }

    public void init() {
        super.init();

        this.buttons.add(new Button(0, 4, 60, 150, 18, "Stop Music"));
        this.addList(new SoundPicker(this, this.getRightHalf(0), "music", ((ExWorld) this.world).getMusicList()) {
            protected @Override List<String> getPickedKeys() {
                return List.of(music.musicName);
            }

            protected @Override void setPickedKeys(List<String> keys) {
                music.musicName = getSingleKey(keys);
            }
        });

        this.fadeOut = new GuiSlider2(200, 4, 16, 10, String.format("Fade Out: %d", this.music.fadeOut), (float) this.music.fadeOut / 5000.0F);
        this.fadeIn = new GuiSlider2(201, 4, 38, 10, String.format("Fade In: %d", this.music.fadeIn), (float) this.music.fadeIn / 5000.0F);
        this.buttons.add(this.fadeOut);
        this.buttons.add(this.fadeIn);
    }

    protected void buttonClicked(Button button) {
        if (this.clickListButton(button)) {
            return;
        }

        if (button.id == 0) {
            this.music.musicName = "";
        }
    }

    public void render(int mouseX, int mouseY, float deltaTime) {
        this.fill(0, 0, this.width, this.height, Integer.MIN_VALUE);
        if (this.music.musicName.isEmpty()) {
            this.drawString(this.font, "Music: Stop Music", 4, 4, 14737632);
        } else {
            this.drawString(this.font, String.format("Music: %s", this.music.musicName), 4, 4, 14737632);
        }

        this.music.fadeOut = (int) (this.fadeOut.sliderValue * 5000.0F + 0.5F);
        this.fadeOut.message = String.format("Fade Out: %d", this.music.fadeOut);

        this.music.fadeIn = (int) (this.fadeIn.sliderValue * 5000.0F + 0.5F);
        this.fadeIn.message = String.format("Fade In: %d", this.music.fadeIn);
        
        super.render(mouseX, mouseY, deltaTime);
    }

    @Override
    public void removed() {
        super.removed();

        this.music.setChanged();
    }

    public static void showUI(Level world, AC_TileEntityMusic entity) {
        Minecraft.instance.setScreen(new AC_GuiMusic(world, entity));
    }

    public boolean isPauseScreen() {
        return false;
    }
}
