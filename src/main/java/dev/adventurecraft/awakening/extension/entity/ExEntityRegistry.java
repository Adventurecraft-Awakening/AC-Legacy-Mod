package dev.adventurecraft.awakening.extension.entity;

import dev.adventurecraft.awakening.entity.AC_EntityBat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityIO;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;

public interface ExEntityRegistry {

    static String getEntityClassType(Entity entity) {
        if (entity instanceof Player) {
            return "Player";
        }
        return ExEntityRegistry.getEntityStringClimbing(entity);
    }

    static String getEntityStringClimbing(Entity entity) {
        String name = null;
        Class<?> next = entity.getClass();
        while (name == null && next != null) {
            name = (String) EntityIO.classIdMap.get(next);
            next = next.getSuperclass();
        }
        return name;
    }

    /** Whether entities of this type remove themselves on their first tick on Peaceful. */
    static boolean isRemovedOnPeaceful(String id) {
        var type = (Class<?>) EntityIO.idClassMap.get(id);
        return type != null && (Monster.class.isAssignableFrom(type) ||
            Ghast.class.isAssignableFrom(type) || AC_EntityBat.class.isAssignableFrom(type));
    }
}
