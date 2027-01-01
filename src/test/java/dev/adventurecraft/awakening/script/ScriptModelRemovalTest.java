package dev.adventurecraft.awakening.script;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ScriptModelRemovalTest {

    @BeforeEach
    void clear() {
        ScriptModelBase.clearAll();
    }

    @Test
    void removeAllTakesWhatIsAttached() {
        var other = new ScriptModel();
        var root = new ScriptModel();
        var bone = new ScriptModelBlockbench();
        var boneInBone = new ScriptModelBlockbench();
        root.add(bone);
        boneInBone.modelAttachment = bone;

        bone.removeFromRendering();
        assertEquals(List.of(other, root, boneInBone), ScriptModelBase.activeModels);
        root.removeAll();
        assertEquals(List.of(other), ScriptModelBase.activeModels);
    }
}
