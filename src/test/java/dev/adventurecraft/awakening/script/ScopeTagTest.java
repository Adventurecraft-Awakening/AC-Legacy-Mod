package dev.adventurecraft.awakening.script;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.NativeJavaClass;
import org.mozilla.javascript.ScriptableObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScopeTagTest {

    private static CompoundTag save(String code) {
        try (Context cx = new Script.CustomContextFactory().enterContext()) {
            var standard = cx.initSafeStandardObjects();
            var scope = cx.newObject(standard);
            scope.setParentScope(standard);
            ScriptableObject.putProperty(standard, "Vec3", new NativeJavaClass(standard, ScriptVec3.class));
            cx.evaluateString(scope, code, "test", 1, null);
            return ScopeTag.getTagFromScope(scope);
        }
    }

    @Test
    void savesArrays() {
        CompoundTag array = save("var a = [7, 'text', true, 0.1];").getCompoundTag("Array_a");
        assertEquals(4, array.getInt("Integer_length"));
        assertEquals(7, array.getShort("Short_0"));
        assertEquals("text", array.getString("String_1"));
        assertTrue(array.getBoolean("Boolean_2"));
        assertEquals(0.1, array.getDouble("Double_3"));
    }

    @Test
    void savesNestedArrays() {
        CompoundTag inner = save("var a = [[], ['x']];").getCompoundTag("Array_a").getCompoundTag("Array_1");
        assertEquals("x", inner.getString("String_0"));
    }

    @Test
    void leavesOutAnArrayInItself() {
        CompoundTag array = save("var a = ['x']; a.push(a);").getCompoundTag("Array_a");
        assertEquals("x", array.getString("String_0"));
        assertFalse(array.hasKey("Array_1"));
    }

    @Test
    void savesVectors() {
        CompoundTag tag = save("var v = new Vec3(1, 2.5, 3); var a = [v];");
        assertEquals(2.5, tag.getCompoundTag("Vec3_v").getDouble("y"));
        assertEquals(3.0, tag.getCompoundTag("Array_a").getCompoundTag("Vec3_0").getDouble("z"));
    }
}
