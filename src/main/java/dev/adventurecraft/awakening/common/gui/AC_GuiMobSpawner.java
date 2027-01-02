package dev.adventurecraft.awakening.common.gui;

import dev.adventurecraft.awakening.chat.ChatFormat;
import dev.adventurecraft.awakening.client.gui.ListItem;
import dev.adventurecraft.awakening.client.gui.ListScreen;
import dev.adventurecraft.awakening.client.gui.ListWidget;
import dev.adventurecraft.awakening.client.gui.ScriptPicker;
import dev.adventurecraft.awakening.common.GuiSlider2;
import dev.adventurecraft.awakening.dom.StyleRule;
import dev.adventurecraft.awakening.item.AC_Items;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.math.IntVec3;
import dev.adventurecraft.awakening.primitives.TickTime;
import dev.adventurecraft.awakening.script.EntityDescriptions;
import dev.adventurecraft.awakening.text.LayoutFormatter;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.tile.entity.AC_TileEntityMobSpawner;
import dev.adventurecraft.awakening.tile.entity.AC_TileEntityMobSpawnerRenderer;
import net.minecraft.client.Lighting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.tileentity.TileEntityRenderDispatcher;
import net.minecraft.world.ItemInstance;
import net.minecraft.world.item.Item;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public class AC_GuiMobSpawner extends ListScreen {

    private static final Pattern NAME_SUFFIX = Pattern.compile("(\\(Scripted\\)|Size: \\d+)$");
    private static final StyleRule SUFFIX_STYLE = ChatFormat.GRAY.toStyle();
    private static final ItemRenderer itemRenderer = new ItemRenderer();

    private AC_TileEntityMobSpawner mobSpawner;
    private static ArrayList<String> entityTypes = new ArrayList<>();
    private GuiSlider2 spawnCountSlider;
    private GuiSlider2 respawnSlider;
    private int displayScreen;
    private Button spawnItemButton;
    Button setOnTrigger;
    Button setOnDetrigger;
    Button setOnUpdate;
    int selectedID;
    private ScriptPicker scriptPicker;

    public AC_GuiMobSpawner(AC_TileEntityMobSpawner entity) {
        this.mobSpawner = entity;
    }

    private static String getDropItemMsg(int itemId) {
        if (itemId == AC_Items.doorKey.id) {
            return "Drop key";
        }
        else if (itemId == AC_Items.heartContainer.id) {
            return "Drop heart container";
        }
        else if (itemId == AC_Items.bossKey.id) {
            return "Drop boss key";
        }
        return "No drop";
    }

    private static String getTriggerButtonMsg(int triggerId, boolean isSet) {
        String suffix = isSet ? ": Set" : ": Not Set";
        if (triggerId < 4) {
            return "Trigger %d%s".formatted(triggerId, suffix);
        }
        else {
            return "OnDeath Trigger %d%s".formatted(triggerId, suffix);
        }
    }

    private static String getSpawnMsg(int spawnId) {
        Item item = Item.items[spawnId];
        if (item != null) {
            return String.format("Spawn Item/Block: %s", item.getDescriptionId());
        }
        return "Spawn Item/Block: None";
    }

    private static String getSpawnOnTypeMsg(AC_TileEntityMobSpawner mobSpawner) {
        if (mobSpawner.spawnOnTrigger) {
            return "Spawn On Trigger";
        }
        if (mobSpawner.spawnOnDetrigger) {
            return "Spawn on Detrigger";
        }
        return "Spawn on Timer";
    }

    @Override
    public void init() {
        super.init();
        var buttons = (List<Button>) this.buttons;
        buttons.clear();

        int width = (this.width - 16) / 4;
        buttons.add(new Button(57, 4, 0, width, 18, "Select Spawn"));
        buttons.add(new Button(58, 4 + 4 + width, 0, width, 18, "Select Drops"));
        buttons.add(new Button(59, 4 + 2 * (4 + width), 0, width, 18, "Select Triggers"));
        buttons.add(new Button(60, 4 + 3 * (4 + width), 0, width, 18, "Select Scripts"));

        int buttonWidth = Math.min(this.width / 2 - 8, 200);

        this.spawnCountSlider = new GuiSlider2(
            50,
            4,
            62,
            10,
            String.format("Spawn Count: %d", this.mobSpawner.spawnNumber),
            (float) this.mobSpawner.spawnNumber / 15.0F
        );
        this.spawnCountSlider.width = buttonWidth;
        buttons.add(this.spawnCountSlider);

        this.respawnSlider = new GuiSlider2(
            51,
            4,
            84,
            10,
            "Respawn Delay: %ss".formatted(formatDelay(this.mobSpawner.respawnDelay)),
            (float) this.mobSpawner.respawnDelay / 12000.0F
        );
        this.respawnSlider.width = buttonWidth;
        buttons.add(this.respawnSlider);

        buttons.add(new Button(53, 4, 106, buttonWidth, 18, getSpawnOnTypeMsg(this.mobSpawner)));

        var button55 = new Button(
            55,
            4,
            126,
            buttonWidth,
            18,
            formatSpawnVec(this.mobSpawner.minSpawnVec, this.mobSpawner.maxSpawnVec)
        );
        buttons.add(button55);

        if (this.displayScreen == 0) {
            this.spawnItemButton = new Button(
                56, 4, 148, buttonWidth - 20, 18, getSpawnMsg(this.mobSpawner.spawnID));
            buttons.add(this.spawnItemButton);

            List<String> names = new ArrayList<>(entityTypes);
            for (String desc : EntityDescriptions.getDescriptions()) {
                names.add(desc + " (Scripted)");
            }
            var list = new ListWidget<MobItem>(this, this.getRightHalf(20), 16, List.of()) {
                protected @Override void onPicked() {
                    mobSpawner.entityID = this.getPickedKey();
                }
            };
            list.setItems(names.stream().map(MobItem::of).toList());
            list.setPickedKey(this.mobSpawner.entityID);
            this.addList(list);
        }
        else if (this.displayScreen == 1) {
            buttons.add(new Button(52, this.width / 2, 22, buttonWidth, 18, getDropItemMsg(this.mobSpawner.dropItem)));
        }
        else if (this.displayScreen == 2) {
            for (int triggerId = 0; triggerId < 8; ++triggerId) {
                String msg = getTriggerButtonMsg(triggerId, this.mobSpawner.isTriggerSet(triggerId));
                buttons.add(new Button(70 + triggerId, this.width / 2, 22 + triggerId * 20, buttonWidth, 18, msg));
            }
        }
        else if (this.displayScreen == 3) {
            this.selectedID = 0;
            this.setOnTrigger = new Button(61, 4, 148, buttonWidth, 20, "");
            this.setOnDetrigger = new Button(62, 4, 170, buttonWidth, 20, "");
            this.setOnUpdate = new Button(63, 4, 192, buttonWidth, 20, "");
            this.resetNames();
            buttons.add(this.setOnTrigger);
            buttons.add(this.setOnDetrigger);
            buttons.add(this.setOnUpdate);

            // TODO: do not recreate widget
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
    protected void buttonClicked(Button button) {
        if (this.clickListButton(button)) {
            return;
        }

        if (button.id == 52) {
            int dropId = this.mobSpawner.dropItem;
            if (dropId == AC_Items.doorKey.id) {
                dropId = AC_Items.heartContainer.id;
            }
            else if (dropId == AC_Items.heartContainer.id) {
                dropId = AC_Items.bossKey.id;
            }
            else if (dropId == AC_Items.bossKey.id) {
                dropId = 0;
            }
            else {
                dropId = AC_Items.doorKey.id;
            }
            this.mobSpawner.dropItem = dropId;
            button.message = getDropItemMsg(dropId);
        }
        else if (button.id == 53) {
            if (this.mobSpawner.spawnOnTrigger) {
                this.mobSpawner.spawnOnTrigger = false;
                this.mobSpawner.spawnOnDetrigger = true;
            }
            else if (this.mobSpawner.spawnOnDetrigger) {
                this.mobSpawner.spawnOnDetrigger = false;
            }
            else {
                this.mobSpawner.spawnOnTrigger = true;
            }
            button.message = getSpawnOnTypeMsg(this.mobSpawner);
        }
        else if (button.id == 55) {
            this.mobSpawner.setSpawnVec();
            button.message = formatSpawnVec(this.mobSpawner.minSpawnVec, this.mobSpawner.maxSpawnVec);
        }
        else if (button.id == 56) {
            var selectedItem = this.minecraft.player.inventory.getSelected();
            if (selectedItem != null) {
                this.mobSpawner.spawnID = selectedItem.id;
                this.mobSpawner.spawnMeta = selectedItem.getAuxValue();
            }
            else {
                this.mobSpawner.spawnID = 0;
                this.mobSpawner.spawnMeta = 0;
            }
            button.message = getSpawnMsg(this.mobSpawner.spawnID);
        }
        else if (button.id >= 57 && button.id <= 60) {
            this.displayScreen = button.id - 57;
            this.init();
        }
        else if (button.id >= 61 && button.id <= 63) {
            if (this.displayScreen == 3) {
                this.selectedID = button.id - 61;
                this.resetNames();
                this.scriptPicker.setPickedKey(this.getScriptFile());
            }
        }
        else if (button.id >= 70 && button.id < 120) {
            if (this.displayScreen == 2) {
                int triggerId = button.id - 70;
                if (this.mobSpawner.isTriggerSet(triggerId)) {
                    this.mobSpawner.setCursor(triggerId);
                    this.mobSpawner.clearTrigger(triggerId);
                    button.message = getTriggerButtonMsg(triggerId, false);
                }
                else {
                    this.mobSpawner.setTrigger(triggerId);
                    button.message = getTriggerButtonMsg(triggerId, true);
                }
            }
        }
    }

    @Override
    public void render(int mouseX, int mouseY, float tickTime) {
        this.fill(0, 0, this.width, this.height, Integer.MIN_VALUE);
        this.renderMob(tickTime);

        int color = 14737632;
        this.drawString(this.font, String.format("Entity Spawn: %s", this.mobSpawner.entityID), 4, 22, color);
        this.drawString(this.font, String.format("Entities Alive: %d", this.mobSpawner.getNumAlive()), 4, 32, color);
        this.drawString(this.font, "Respawn In: %ss".formatted(formatDelay(this.mobSpawner.delay)), 4, 42, color);
        if (this.mobSpawner.hasDroppedItem) {
            this.drawString(this.font, "Has Dropped An Item", 4, 52, color);
        }
        else {
            this.drawString(this.font, "Has Not Dropped An Item", 4, 52, color);
        }

        this.mobSpawner.spawnNumber = (int) (this.spawnCountSlider.sliderValue * 15.0F + 0.5F);
        this.spawnCountSlider.message = String.format("Spawn Count: %d", this.mobSpawner.spawnNumber);

        this.mobSpawner.respawnDelay = (int) (this.respawnSlider.sliderValue * 12000.0F + 0.5F);
        this.respawnSlider.message = "Respawn Delay: %ss".formatted(formatDelay(this.mobSpawner.respawnDelay));

        if (this.displayScreen == 0) {
            this.spawnItemButton.active = this.mobSpawner.usesSpawnItem();
            this.renderHeldItem(4 + Math.min(this.width / 2 - 8, 200) - 18, 148);
        }
        super.render(mouseX, mouseY, tickTime);
    }

    /** Shows what the button for the item to spawn would take. */
    private void renderHeldItem(int x, int y) {
        this.fill(x, y, x + 18, y + 18, 0xff404040);
        ItemInstance item = this.minecraft.player.inventory.getSelected();
        if (item == null) {
            return;
        }
        GL11.glPushMatrix();
        GL11.glRotatef(120.0F, 1.0F, 0.0F, 0.0F);
        Lighting.turnOn();
        GL11.glPopMatrix();
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        GL11.glEnable(GL11.GL_DEPTH_TEST); // Blocks such as fences have several boxes.
        itemRenderer.renderAndDecorateItem(this.font, this.minecraft.textures, item, x + 1, y + 1);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL12.GL_RESCALE_NORMAL);
        Lighting.turnOff();
        if (!this.spawnItemButton.active) {
            this.fill(x, y, x + 18, y + 18, 0xa0404040);
        }
    }

    private void renderMob(float tickTime) {
        // Below the buttons on the left, or next to the text at the top if there is no space.
        int y = switch (this.displayScreen) {
            case 0 -> 170;
            case 3 -> 216;
            default -> 148;
        };
        int width = Math.min(this.width / 2 - 8, 200);
        var box = new IntRect(4, y, width, this.height - y - 4);
        if (box.h < 50) {
            box = new IntRect(4 + width - 40, 22, 40, 38);
        }
        this.fill(box.left(), box.top(), box.right(), box.bot(), 0x80000000);

        var renderer = TileEntityRenderDispatcher.instance.getRenderer(this.mobSpawner);
        ((AC_TileEntityMobSpawnerRenderer) renderer).renderMobInMenu(this.mobSpawner, box, tickTime);
    }

    @Override
    public void removed() {
        super.removed();

        this.mobSpawner.setChanged();
    }

    public static void showUI(AC_TileEntityMobSpawner entity) {
        Minecraft.instance.setScreen(new AC_GuiMobSpawner(entity));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void resetNames() {
        this.setOnTrigger.message = "OnSpawn: " + this.mobSpawner.onTriggerScriptFile;
        this.setOnDetrigger.message = "OnDeath: " + this.mobSpawner.onDetriggerScriptFile;
        this.setOnUpdate.message = "OnUpdate: " + this.mobSpawner.onUpdateScriptFile;

        if (this.selectedID == 0) {
            this.setOnTrigger.message = "OnSpawn (selected): " + this.mobSpawner.onTriggerScriptFile;
        }
        else if (this.selectedID == 1) {
            this.setOnDetrigger.message = "OnDeath (selected): " + this.mobSpawner.onDetriggerScriptFile;
        }
        else if (this.selectedID == 2) {
            this.setOnUpdate.message = "OnUpdate (selected): " + this.mobSpawner.onUpdateScriptFile;
        }
    }

    private String getScriptFile() {
        return switch (this.selectedID) {
            case 0 -> this.mobSpawner.onTriggerScriptFile;
            case 1 -> this.mobSpawner.onDetriggerScriptFile;
            case 2 -> this.mobSpawner.onUpdateScriptFile;
            default -> "";
        };
    }

    private void updateScriptFile(String var1) {
        if (this.selectedID == 0) {
            this.mobSpawner.onTriggerScriptFile = var1;
        }
        else if (this.selectedID == 1) {
            this.mobSpawner.onDetriggerScriptFile = var1;
        }
        else if (this.selectedID == 2) {
            this.mobSpawner.onUpdateScriptFile = var1;
        }
        this.resetNames();
    }

    private static String formatDelay(int delay) {
        return TickTime.FULL_TIME_FORMAT.format(new TickTime(delay));
    }

    private static String formatSpawnVec(IntVec3 min, IntVec3 max) {
        return String.format("Spawn: (%d, %d, %d), (%d, %d, %d)", min.x(), min.y(), min.z(), max.x(), max.y(), max.z());
    }

    static {
        entityTypes.add("Bat");
        entityTypes.add("Boat");
        entityTypes.add("Chicken");
        entityTypes.add("Cow");
        entityTypes.add("Creeper");
        entityTypes.add("Falling Block");
        entityTypes.add("Ghast");
        entityTypes.add("Giant");
        entityTypes.add("Item");
        entityTypes.add("Minecart");
        entityTypes.add("Minecart Chest");
        entityTypes.add("Minecart Furnace");
        entityTypes.add("Pig Zombie");
        entityTypes.add("Pig");
        entityTypes.add("Primed Tnt");
        entityTypes.add("Rat");
        entityTypes.add("Sheep");
        entityTypes.add("Skeleton");
        entityTypes.add("Skeleton Boss");
        entityTypes.add("Skeleton Rifle");
        entityTypes.add("Skeleton Shotgun");
        entityTypes.add("Skeleton Sword");
        entityTypes.add("Slime");
        entityTypes.add("Slime Size: 1");
        entityTypes.add("Slime Size: 2");
        entityTypes.add("Slime Size: 4");
        entityTypes.add("Slime Size: 8");
        entityTypes.add("Slime Size: 16");
        entityTypes.add("Squid");
        entityTypes.add("Spider");
        entityTypes.add("Spider Skeleton");
        entityTypes.add("Spider Skeleton Sword");
        entityTypes.add("Wolf");
        entityTypes.add("Wolf (Angry)");
        entityTypes.add("Wolf (Tame)");
        entityTypes.add("Zombie");
        entityTypes.add("ZombiePistol");
    }

    private record MobItem(String name, TextLayout displayName) implements ListItem {

        static MobItem of(String name) {
            var suffix = NAME_SUFFIX.matcher(name);
            int end = suffix.find() ? suffix.start() : name.length();
            var out = new LayoutFormatter(StyleSchema.DRAWN);
            out.write(name.substring(0, end));
            out.write(name.substring(end), SUFFIX_STYLE);
            return new MobItem(name, out.build());
        }

        public @Override String key() {
            return this.name;
        }
    }
}
