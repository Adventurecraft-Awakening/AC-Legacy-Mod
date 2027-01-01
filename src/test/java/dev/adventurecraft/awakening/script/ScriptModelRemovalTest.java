package dev.adventurecraft.awakening.script;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ScriptModelRemovalTest {

    @BeforeEach
    void clear() {
        ScriptModelBase.clearAll();
    }

    @Test
    @Timeout(value = 5, threadMode = Timeout.ThreadMode.SEPARATE_THREAD) // It hung on models that are attached in a circle.
    void removeAllTakesWhatIsAttached() {
        var other = new ScriptModel();
        var root = new ScriptModel();
        var bone = new ScriptModelBlockbench();
        var boneInBone = new ScriptModelBlockbench();
        root.add(bone);
        boneInBone.modelAttachment = bone;
        other.add(other);

        bone.removeFromRendering();
        assertEquals(List.of(other, root, boneInBone), ScriptModelBase.activeModels);
        root.removeAll();
        assertEquals(List.of(other), ScriptModelBase.activeModels);
    }
}
