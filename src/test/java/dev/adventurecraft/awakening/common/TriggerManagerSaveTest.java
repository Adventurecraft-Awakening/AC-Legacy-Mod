package dev.adventurecraft.awakening.common;

import dev.adventurecraft.awakening.world.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TriggerManagerSaveTest {

    @Test
    void keepsEveryAreaOfASourceUnderItsId() {
        var manager = new AC_TriggerManager(null);
        TriggerAreaCopyTest.put(manager, 0, 0, TriggerAreaCopyTest.area(0, 0, 0, 1, 1, 1));
        TriggerAreaCopyTest.put(manager, 0, 3, TriggerAreaCopyTest.area(4, 4, 4, 5, 5, 5));
        TriggerAreaCopyTest.put(manager, 0, -7, TriggerAreaCopyTest.area(-9, 8, -9, -8, 9, -8));
        TriggerAreaCopyTest.put(manager, 20, 2, TriggerAreaCopyTest.area(20, 0, 0, 21, 1, 1));

        var loaded = new AC_TriggerManager(null);
        loaded.loadFromTagCompound(manager.getTagCompound());

        assertEquals(3, loaded.triggerAreas.get(new BlockPos(0, 0, 0)).size());
        assertEquals(manager.triggerAreas, loaded.triggerAreas);
    }
}
