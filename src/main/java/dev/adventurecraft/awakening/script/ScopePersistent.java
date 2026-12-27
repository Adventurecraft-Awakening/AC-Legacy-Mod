package dev.adventurecraft.awakening.script;

import net.minecraft.nbt.CompoundTag;

/** Plain data that {@link ScopeTag} saves. It also has to load the type that the object is saved as. */
public interface ScopePersistent {

    /** Saves this object as "Type_name", like the other variables in the tag. */
    void saveTo(CompoundTag scope, String name);
}
