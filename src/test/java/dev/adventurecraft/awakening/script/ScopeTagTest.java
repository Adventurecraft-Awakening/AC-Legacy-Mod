package dev.adventurecraft.awakening.script;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.NativeJavaClass;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScopeTagTest {

    /** Returns a string like the script API does. */
    public static class Source {

        public String getName() {
            return "text";
        }
    }

    private Context cx;
    private Scriptable standard;

    @BeforeEach
    void enter() {
        this.cx = new Script.CustomContextFactory().enterContext();
        this.standard = this.cx.initSafeStandardObjects();
        Script.CustomContextFactory.convertVectorsToJson(this.cx, this.standard);
        ScriptableObject.putProperty(this.standard, "Vec3", new NativeJavaClass(this.standard, ScriptVec3.class));
        ScriptableObject.putProperty(this.standard, "source", Context.javaToJS(new Source(), this.standard));
    }

    @AfterEach
    void exit() {
        this.cx.close();
    }

    private Scriptable newScope() {
        Scriptable scope = this.cx.newObject(this.standard);
        scope.setParentScope(this.standard);
        return scope;
    }

    private Object run(Scriptable scope, String code) {
        return this.cx.evaluateString(scope, code, "test", 1, null);
    }

    /** Runs the code, saves its variables and loads them into a new scope. */
    private Scriptable reload(String code, boolean extended) {
        Scriptable before = this.newScope();
        this.run(before, code);
        Scriptable after = this.newScope();
        ScopeTag.loadScopeFromTag(after, new ScopeTag(() -> extended).getTagFromScope(before));
        return after;
    }

    private void assertReloaded(String code, String condition) {
        assertEquals(true, this.run(this.reload(code, true), condition), code + " -> " + condition);
    }

    @Test
    void keepsArrays() {
        this.assertReloaded("var a = [7, 'x', true, 0.1, [], ['y']];",
            "JSON.stringify(a) === '[7,\"x\",true,0.1,[],[\"y\"]]'");
        this.assertReloaded("var a = new Array(5); a[3] = 2;", "a.length === 5 && a[3] === 2 && !(2 in a)");
    }

    @Test
    void keepsNullInArrays() {
        this.assertReloaded("var a = [1, null];", "a.indexOf(null) === 1");
    }

    @Test
    void keepsVectorsAndStringsOfTheApi() {
        this.assertReloaded("var v = new Vec3(1, 2.5, 3); var a = [v];", "v.y === 2.5 && a[0].z === 3");
        this.assertReloaded("var s = source.getName();", "s === 'text'");
    }

    @Test
    void vectorsBecomeJson() {
        ScriptableObject.putProperty(this.standard, "turn", Context.javaToJS(new ScriptVecRot(90, -5), this.standard));
        assertEquals("{\"at\":[{\"x\":1,\"y\":2.5,\"z\":3}],\"turn\":{\"yaw\":90,\"pitch\":-5}}",
            this.run(this.newScope(), "JSON.stringify({at: [new Vec3(1, 2.5, 3)], turn: turn})"));
        assertEquals("{\"at\":{\"x\":1,\"y\":2.5,\"z\":0}}", this.run(this.newScope(),
            "JSON.stringify({at: new Vec3(1, 2.5, 3)}, (key, value) => value == 3 ? 0 : value)"));
    }

    @Test
    void leavesOutArraysThatCanNotBeSavedWhole() {
        this.assertReloaded("var a = [1, {}];", "typeof a === 'undefined'");
        this.assertReloaded("var a = [1]; a.push(a);", "typeof a === 'undefined'");
    }

    @Test
    void scriptsCanDeclareTheirConstAgain() {
        for (boolean extended : new boolean[] {false, true}) {
            String code = "const n = 5, a = [1];";
            Scriptable after = this.reload(code, extended);
            this.run(after, code);
            assertEquals(true, this.run(after, "n === 5 && a[0] === 1"));
        }
    }

    @Test
    void savesOnlyPrimitivesWithoutTheGameRule() {
        Scriptable after = this.reload("var n = 1, s = 'x', b = true, a = [1], v = new Vec3(1);", false);
        assertEquals(true, this.run(after, "n === 1 && s === 'x' && b === true"));
        assertEquals(true, this.run(after, "typeof a === 'undefined' && typeof v === 'undefined'"));
    }

    @Test
    void loadsAnArrayWithADamagedLength() {
        var array = new CompoundTag();
        array.putInt("Integer_length", -5);
        array.putShort("Short_1", (short) 7);
        var tag = new CompoundTag();
        tag.putTag("Array_a", array);
        Scriptable after = this.newScope();
        ScopeTag.loadScopeFromTag(after, tag);
        assertTrue((boolean) this.run(after, "a.length === 2 && a[1] === 7"));
    }
}
