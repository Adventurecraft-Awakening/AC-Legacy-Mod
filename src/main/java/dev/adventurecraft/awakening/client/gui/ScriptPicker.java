package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.client.gui.components.IconButton;
import dev.adventurecraft.awakening.common.AC_JScriptHandler;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.layout.IntRect;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;

/** The scripts of the map, with buttons to reload them and to pick none. */
public abstract class ScriptPicker extends FilePickerWidget {

    private final Button reloadButton;
    private final Button clearButton;

    public ScriptPicker(Screen parent, IntRect layoutRect) {
        super(parent, layoutRect, FILE_COLUMNS);
        this.setFiles(this.getHandler().getFiles());
        this.reloadButton = this.addButton(IconButton.RELOAD, "filePicker.reloadScripts");
        this.clearButton = this.addButton(IconButton.CLEAR, "filePicker.clearScript");
    }

    @Override
    public boolean buttonClicked(Button button) {
        if (button == this.reloadButton) {
            this.reload();
            return true;
        }
        else if (button == this.clearButton) {
            this.pickNone();
            return true;
        }
        return super.buttonClicked(button);
    }

    private void reload() {
        this.getHandler().loadScripts();
        this.setFiles(this.getHandler().getFiles());
    }

    private AC_JScriptHandler getHandler() {
        return ((ExWorld) this.client.level).getScriptHandler();
    }
}
