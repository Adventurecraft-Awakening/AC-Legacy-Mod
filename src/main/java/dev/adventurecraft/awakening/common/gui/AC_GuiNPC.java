package dev.adventurecraft.awakening.common.gui;

import dev.adventurecraft.awakening.client.gui.FilePickerWidget;
import dev.adventurecraft.awakening.client.gui.ListScreen;
import dev.adventurecraft.awakening.client.gui.ScriptPicker;
import dev.adventurecraft.awakening.entity.AC_EntityNPC;
import dev.adventurecraft.awakening.tile.entity.AC_TileEntityNpcPath;
import dev.adventurecraft.awakening.extension.entity.ExMob;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;

import java.nio.file.Path;

public class AC_GuiNPC extends ListScreen {

    private AC_EntityNPC npc;
    private EditBox npcName;
    private EditBox chatMsg;
    private int selectedID = 0;
    private FilePickerWidget skinPicker;
    private ScriptPicker scriptPicker;
    private Button setOnCreated;
    private Button setOnUpdate;
    private Button setOnPathReached;
    private Button setOnAttacked;
    private Button setOnDeath;
    private Button setOnInteraction;
    private int page = 0;

    public AC_GuiNPC(AC_EntityNPC var1) {
        this.npc = var1;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.page == 0) {
            this.npcName.tick();
            this.chatMsg.tick();
        }
    }

    @Override
    public void init() {
        super.init();
        this.buttons.clear();

        final int w4 = (this.width - 16) / 4;
        this.buttons.add(new Button(-20, 4, 0, w4, 18, "Misc"));
        this.buttons.add(new Button(-21, 4 + 4 + w4, 0, w4, 18, "Script"));

        if (this.page == 0) {
            this.npcName = new EditBox(this, this.font, 4, 40, 160, 20, this.npc.npcName);
            this.npcName.active = true;
            this.npcName.setMaxLength(32);

            this.chatMsg = new EditBox(this, this.font, 4, 80, 160, 20, this.npc.chatMsg);
            this.chatMsg.active = false;
            this.chatMsg.setMaxLength(32);

            this.buttons.add(new Button(-1, 4, 104, 160, 18, "Delete NPC"));

            var pathBtn = new Button(-2, 4, 124, 160, 18, "Path To Home");
            this.buttons.add(pathBtn);
            if (!this.npc.pathToHome) {
                pathBtn.message = "Don't Path Home";
            }

            var trackBtn = new Button(-3, 4, 144, 160, 18, "Track Player");
            this.buttons.add(trackBtn);
            if (!this.npc.trackPlayer) {
                trackBtn.message = "Don't Track Player";
            }

            var attackBtn = new Button(-4, 4, 164, 160, 18, "Can be attacked");
            this.buttons.add(attackBtn);
            if (!this.npc.isAttackable) {
                attackBtn.message = "Can't be attacked";
            }

            this.buttons.add(new Button(0, 4, 184, 160, 18, "Player Skin"));

            this.skinPicker = new FilePickerWidget(this, this.getRightHalf(20), FilePickerWidget.IMAGE_COLUMNS) {
                protected @Override String getKey(Path file) {
                    return "/npc/" + super.getKey(file);
                }

                protected @Override void onPicked() {
                    setSkin(this.getPickedKey());
                }
            };
            this.skinPicker.setFolder("npc");
            this.skinPicker.setPickedKey(this.npc.getTexture());
            this.addList(this.skinPicker);
        }
        else if (this.page == 1) {
            this.selectedID = 0;

            int buttonWidth = Math.min(this.width / 2 - 8, 200);
            this.setOnCreated = new Button(0, 4, 24, buttonWidth, 20, "");
            this.setOnUpdate = new Button(1, 4, 46, buttonWidth, 20, "");
            this.setOnPathReached = new Button(2, 4, 68, buttonWidth, 20, "");
            this.setOnAttacked = new Button(3, 4, 90, buttonWidth, 20, "");
            this.setOnDeath = new Button(4, 4, 112, buttonWidth, 20, "");
            this.setOnInteraction = new Button(5, 4, 134, buttonWidth, 20, "");
            this.buttons.add(this.setOnCreated);
            this.buttons.add(this.setOnUpdate);
            this.buttons.add(this.setOnPathReached);
            this.buttons.add(this.setOnAttacked);
            this.buttons.add(this.setOnDeath);
            this.buttons.add(this.setOnInteraction);
            this.resetScriptNames();

            this.scriptPicker = new ScriptPicker(this, this.getRightHalf(20)) {
                protected @Override void onPicked() {
                    updateScriptFile(this.getPickedKey());
                }
            };
            this.scriptPicker.setPickedKey(this.getScriptFile());
            this.addList(this.scriptPicker);
        }
    }

    @Override
    protected void keyPressed(char ch, int key) {
        if (this.page == 0) {
            this.npcName.charTyped(ch, key);
            this.chatMsg.charTyped(ch, key);
        }

        super.keyPressed(ch, key);
    }

    @Override
    protected void buttonClicked(Button btn) {
        if (this.clickListButton(btn)) {
            return;
        }

        if (btn.id <= -20) {
            this.page = Math.abs(btn.id + 20);
            this.init();
            return;
        }

        if (this.page == 0) {
            if (btn.id == -1) {
                this.npc.remove();
                Minecraft.instance.setScreen(null);
            }
            else if (btn.id == -2) {
                this.npc.pathToHome = !this.npc.pathToHome;
                if (this.npc.pathToHome) {
                    btn.message = "Path To Home";
                }
                else {
                    btn.message = "Don't Path Home";
                }
            }
            else if (btn.id == -3) {
                this.npc.trackPlayer = !this.npc.trackPlayer;
                if (this.npc.trackPlayer) {
                    btn.message = "Track Player";
                }
                else {
                    this.npc.entityToTrack = null;
                    btn.message = "Don't Track Player";
                }
            }
            else if (btn.id == -4) {
                this.npc.isAttackable = !this.npc.isAttackable;
                if (this.npc.isAttackable) {
                    btn.message = "Can be attacked";
                }
                else {
                    btn.message = "Can't be attacked";
                }
            }
            else if (btn.id == 0) {
                this.setSkin("/mob/char.png");
                this.skinPicker.setPickedKey(this.npc.getTexture());
            }
        }
        else if (this.page == 1) {
            if (btn.id < 6) {
                this.selectedID = btn.id;
                this.resetScriptNames();
                this.scriptPicker.setPickedKey(this.getScriptFile());
            }
        }

        this.markUnsaved();
    }

    private void setSkin(String texture) {
        ((ExMob) this.npc).setTexture(texture);
        this.markUnsaved();
    }

    private void markUnsaved() {
        this.npc.level.getChunkAt((int) this.npc.x, (int) this.npc.z).markUnsaved();
    }

    private String getScriptFile() {
        return switch (this.selectedID) {
            case 0 -> this.npc.getOnCreated();
            case 1 -> this.npc.getOnUpdate();
            case 2 -> this.npc.getOnPathReached();
            case 3 -> this.npc.getOnAttacked();
            case 4 -> this.npc.getOnDeath();
            case 5 -> this.npc.getOnInteraction();
            default -> "";
        };
    }

    private void updateScriptFile(String name) {
        switch (this.selectedID) {
            case 0 -> this.npc.setOnCreated(name);
            case 1 -> this.npc.setOnUpdate(name);
            case 2 -> this.npc.setOnPathReached(name);
            case 3 -> this.npc.setOnAttacked(name);
            case 4 -> this.npc.setOnDeath(name);
            case 5 -> this.npc.setOnInteraction(name);
        }
        this.resetScriptNames();
        this.markUnsaved();
    }

    private void resetScriptNames() {
        AC_EntityNPC npc = this.npc;
        this.setMessage(this.setOnCreated, "OnNewSave", npc.getOnCreated());
        this.setMessage(this.setOnUpdate, "OnUpdate", npc.getOnUpdate());
        this.setMessage(this.setOnPathReached, "OnPathReached", npc.getOnPathReached());
        this.setMessage(this.setOnAttacked, "OnAttacked", npc.getOnAttacked());
        this.setMessage(this.setOnDeath, "OnDeath", npc.getOnDeath());
        this.setMessage(this.setOnInteraction, "OnInteraction", npc.getOnInteraction());
    }

    private void setMessage(Button button, String label, String value) {
        if (button.id == this.selectedID) {
            label += " (selected)";
        }
        button.message = String.format("%s: %s", label, value);
    }

    @Override
    protected void mouseClicked(int var1, int var2, int var3) {
        super.mouseClicked(var1, var2, var3);
        if (this.page == 0) {
            this.npcName.clicked(var1, var2, var3);
            this.chatMsg.clicked(var1, var2, var3);
        }
    }

    @Override
    public void render(int var1, int var2, float var3) {
        this.renderBackground();
        if (this.page == 0) {
            this.drawString(this.font, "NPC Name", 4, 28, 14737632);
            this.drawString(this.font, "Chat Message", 4, 68, 14737632);
            this.npcName.render();
            this.chatMsg.render();
            this.npc.npcName = this.npcName.getValue();
            this.npc.chatMsg = this.chatMsg.getValue();
        }

        super.render(var1, var2, var3);
    }

    public static void showUI(AC_EntityNPC var0) {
        AC_TileEntityNpcPath.lastEntity = var0;
        Minecraft.instance.setScreen(new AC_GuiNPC(var0));
    }
}
