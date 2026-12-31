package dev.adventurecraft.awakening.script;

import net.minecraft.world.ItemInstance;

@SuppressWarnings("unused")
public class ScriptItem implements ScopeTransient {

    public ItemInstance item;

    public ScriptItem(ItemInstance item) {
        this.item = item;
    }

    public ScriptItem(int itemID) {
        this.item = new ItemInstance(itemID, 1, 0);
    }

    public ScriptItem(int itemID, int quantity) {
        this.item = new ItemInstance(itemID, quantity, 0);
    }

    public ScriptItem(int itemID, int quantity, int damage) {
        this.item = new ItemInstance(itemID, quantity, damage);
    }

    public int getItemID() {
        return this.item.id;
    }

    public void setItemID(int var1) {
        this.item.id = var1;
    }

    public int getQuantity() {
        return this.item.count;
    }

    public void setQuantity(int var1) {
        this.item.count = var1;
    }

    public int getDamage() {
        return this.item.getAuxValue();
    }

    public void setDamage(int var1) {
        this.item.setDamage(var1);
    }

    public int getMaxDamage() {
        return this.item.getMaxDamage();
    }

    public ScriptItem copy() {
        return new ScriptItem(this.item.copy());
    }
}
