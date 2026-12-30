package dev.adventurecraft.awakening.script;

import net.minecraft.nbt.CompoundTag;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;

/** Plain data that {@link ScopeTag} saves. To load it, ScopeTag has to know the type that it is saved as. */
public interface ScopePersistent {

    /** Saves this object as "Type_name", like the other variables in the tag. */
    void save(CompoundTag scope, String name);

    /** Loads what {@link #save} put under that name. */
    void load(CompoundTag data);

    /** The public fields of an object, to show it or to turn it into JSON. */
    static Map<String, Object> fieldsOf(ScopePersistent object) {
        var fields = new LinkedHashMap<String, Object>();
        // Java promises no order, but gives them as they are declared.
        for (Field field : object.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            try {
                fields.put(field.getName(), field.get(object));
            }
            catch (IllegalAccessException ex) {
                throw new IllegalStateException(ex); // Only if the class isn't public, and scripts couldn't use it then.
            }
        }
        return fields;
    }
}
