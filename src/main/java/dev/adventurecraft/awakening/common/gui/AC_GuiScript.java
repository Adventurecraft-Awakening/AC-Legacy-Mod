package dev.adventurecraft.awakening.common.gui;

import dev.adventurecraft.awakening.client.gui.ListScreen;
import dev.adventurecraft.awakening.client.gui.ScriptPicker;
import dev.adventurecraft.awakening.tile.entity.AC_TileEntityScript;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;

public class AC_GuiScript extends ListScreen {
    AC_TileEntityScript script;
    Button setOnTrigger;
    Button setOnDetrigger;
    Button setOnUpdate;
    int selectedID;
    private ScriptPicker scriptPicker;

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

        this.scriptPicker = new ScriptPicker(this, this.getRightHalf(0)) {
            protected @Override void onPicked() {
                updateScriptFile(this.getPickedKey());
            }
        };
        this.scriptPicker.setPickedKey(this.getScriptFile());
        this.addList(this.scriptPicker);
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
        if (this.clickListButton(var1)) {
            return;
        }

        if (var1.id < 3) {
            this.selectedID = var1.id;
            this.resetNames();
            this.scriptPicker.setPickedKey(this.getScriptFile());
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
