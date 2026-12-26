package dev.adventurecraft.awakening.common;

import dev.adventurecraft.awakening.layout.IntBox;
import dev.adventurecraft.awakening.world.BlockPos;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TriggerAreaCopyTest {

    /** A section at the origin with the margin of two blocks that meshing reads around it. */
    static final IntBox BOX = new IntBox(-2, -2, -2, 18, 18, 18);

    static AC_TriggerArea area(int x0, int y0, int z0, int x1, int y1, int z1) {
        return new AC_TriggerArea(new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1));
    }

    /** Stores the area without activating blocks, which needs a level. */
    static void put(AC_TriggerManager manager, int source, int id, AC_TriggerArea area) {
        manager.triggerAreas
            .computeIfAbsent(new BlockPos(source, 0, 0), _ -> new Int2ObjectOpenHashMap<>())
            .put(id, area);
    }

    @Test
    void intersectsAtTheEdgesOfTheBox() {
        assertTrue(area(-9, -9, -9, -2, -2, -2).intersects(BOX));
        assertTrue(area(17, 17, 17, 30, 30, 30).intersects(BOX));
        assertTrue(area(-99, -99, -99, 99, 99, 99).intersects(BOX));

        assertFalse(area(-9, 0, 0, -3, 5, 5).intersects(BOX));
        assertFalse(area(18, 0, 0, 30, 5, 5).intersects(BOX));
        assertFalse(area(0, -9, 0, 5, -3, 5).intersects(BOX));
        assertFalse(area(0, 18, 0, 5, 30, 5).intersects(BOX));
        assertFalse(area(0, 0, -9, 5, 5, -3).intersects(BOX));
        assertFalse(area(0, 0, 18, 5, 5, 30).intersects(BOX));
    }

    @Test
    void copyAgreesWithTheManagerInsideTheBox() {
        var random = new Random(1);
        var manager = new AC_TriggerManager(null);
        for (int i = 0; i < 40; i++) {
            int x = random.nextInt(-12, 26);
            int y = random.nextInt(-12, 26);
            int z = random.nextInt(-12, 26);
            put(manager, i / 2, i % 2, area(
                x, y, z, x + random.nextInt(6), y + random.nextInt(6), z + random.nextInt(6)));
        }

        List<AC_TriggerArea> copy = new ArrayList<>();
        manager.copyAreas(BOX, copy);
        assertFalse(copy.isEmpty());
        assertTrue(copy.size() < 40);

        for (int x = BOX.x0; x < BOX.x1; x++) {
            for (int y = BOX.y0; y < BOX.y1; y++) {
                for (int z = BOX.z0; z < BOX.z1; z++) {
                    int bx = x, by = y, bz = z;
                    assertEquals(
                        manager.isActivated(x, y, z),
                        copy.stream().anyMatch(a -> a.isPointInside(bx, by, bz)));
                }
            }
        }
    }

    @Test
    void copyKeepsAreasTheManagerDropsLater() {
        var manager = new AC_TriggerManager(null);
        put(manager, 0, 0, area(1, 1, 1, 2, 2, 2));

        List<AC_TriggerArea> copy = new ArrayList<>();
        manager.copyAreas(BOX, copy);
        manager.triggerAreas.clear();

        assertEquals(List.of(area(1, 1, 1, 2, 2, 2)), copy);
    }
}
