package dev.adventurecraft.awakening.script;

import net.minecraft.nbt.CompoundTag;

/** Plain data that {@link ScopeTag} saves. To load it, ScopeTag has to know the type that it is saved as. */
public interface ScopePersistent {

    /** Saves this object as "Type_name", like the other variables in the tag. */
    void save(CompoundTag scope, String name);

    /** Loads what {@link #save} put under that name. */
    void load(CompoundTag data);
}
