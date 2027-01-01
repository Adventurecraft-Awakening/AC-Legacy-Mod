package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.client.gui.components.IconButton;
import dev.adventurecraft.awakening.common.AC_JScriptHandler;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.layout.IntRect;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;

/** The scripts of the map, with buttons to reload them and to pick none. */
public abstract class ScriptPicker extends FilePickerWidget {

    public ScriptPicker(Screen parent, IntRect layoutRect) {
        super(parent, layoutRect, FILE_COLUMNS);
        this.setFiles(this.getHandler().getFiles());
        this.addButton(IconButton.RELOAD, "filePicker.reloadScripts", this::reload);
        this.addButton(IconButton.CLEAR, "filePicker.clearScript", () -> this.setPickedKeys(List.of()));
    }

    private void reload() {
        this.getHandler().loadScripts();
        this.setFiles(this.getHandler().getFiles());
    }

    private AC_JScriptHandler getHandler() {
        return ((ExWorld) this.client.level).getScriptHandler();
    }
}
