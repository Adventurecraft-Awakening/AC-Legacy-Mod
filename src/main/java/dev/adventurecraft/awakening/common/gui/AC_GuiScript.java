package dev.adventurecraft.awakening.common.gui;

import dev.adventurecraft.awakening.client.gui.FilePickerScreen;
import dev.adventurecraft.awakening.tile.entity.AC_TileEntityScript;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;

public class AC_GuiScript extends FilePickerScreen {
    AC_TileEntityScript script;
    Button setOnTrigger;
    Button setOnDetrigger;
    Button setOnUpdate;
    int selectedID;

    public AC_GuiScript(AC_TileEntityScript var1) {
        this.script = var1;
    }

    @Override
    public void init() {
        super.init();

        this.selectedID = 0;
        int buttonWidth = Math.min(this.width / 2 - 8, 200);
        this.setOnTrigger = new Button(0, 4, 4, buttonWidth, 20, "OnTrigger (selected): " + this.script.onTriggerScriptFile);
        this.setOnDetrigger = new Button(1, 4, 26, buttonWidth, 20, "OnDetrigger: " + this.script.onDetriggerScriptFile);
        this.setOnUpdate = new Button(2, 4, 48, buttonWidth, 20, "OnUpdate: " + this.script.onUpdateScriptFile);
        this.buttons.add(this.setOnTrigger);
        this.buttons.add(this.setOnDetrigger);
        this.buttons.add(this.setOnUpdate);

        this.buttons.add(new Button(3, 4, 70, buttonWidth, 20, "Reload Scripts"));
        this.buttons.add(new Button(4, 4, 92, buttonWidth, 20, "None"));
        this.addScriptPicker(0, this::getScriptFile, this::updateScriptFile);
    }

    private void resetNames() {
        this.setOnTrigger.message = "OnTrigger: " + this.script.onTriggerScriptFile;
        this.setOnDetrigger.message = "OnDetrigger: " + this.script.onDetriggerScriptFile;
        this.setOnUpdate.message = "OnUpdate: " + this.script.onUpdateScriptFile;
        if (this.selectedID == 0) {
            this.setOnTrigger.message = "OnTrigger (selected): " + this.script.onTriggerScriptFile;
        } else if (this.selectedID == 1) {
            this.setOnDetrigger.message = "OnDetrigger (selected): " + this.script.onDetriggerScriptFile;
        } else if (this.selectedID == 2) {
            this.setOnUpdate.message = "OnUpdate (selected): " + this.script.onUpdateScriptFile;
        }
    }

    @Override
    protected void buttonClicked(Button var1) {
        if (this.clickPickerButton(var1)) {
            return;
        }

        if (var1.id < 3) {
            this.selectedID = var1.id;
            this.resetNames();
        } else if (var1.id == 3) {
            this.reloadScripts();
        } else if (var1.id == 4) {
            this.updateScriptFile("");
        }
    }

    private String getScriptFile() {
        return switch (this.selectedID) {
            case 0 -> this.script.onTriggerScriptFile;
            case 1 -> this.script.onDetriggerScriptFile;
            case 2 -> this.script.onUpdateScriptFile;
            default -> "";
        };
    }

    private void updateScriptFile(String var1) {
        if (this.selectedID == 0) {
            this.script.onTriggerScriptFile = var1;
        } else if (this.selectedID == 1) {
            this.script.onDetriggerScriptFile = var1;
        } else if (this.selectedID == 2) {
            this.script.onUpdateScriptFile = var1;
        }
        this.script.setChanged();
        this.resetNames();
    }

    @Override
    public void render(int var1, int var2, float var3) {
        this.fill(0, 0, this.width, this.height, Integer.MIN_VALUE);
        super.render(var1, var2, var3);
    }

    public static void showUI(AC_TileEntityScript var0) {
        Minecraft.instance.setScreen(new AC_GuiScript(var0));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
