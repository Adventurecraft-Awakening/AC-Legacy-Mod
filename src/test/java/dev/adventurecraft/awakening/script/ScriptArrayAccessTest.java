package dev.adventurecraft.awakening.script;

import org.junit.jupiter.api.Test;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.EvaluatorException;
import org.mozilla.javascript.ScriptableObject;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ScriptArrayAccessTest {

    /** Returns arrays like the script API does. */
    public static class Source {

        public ScriptVec3[] vectors() {
            return new ScriptVec3[] {new ScriptVec3(1.0, 2.0, 3.0)};
        }

        public Object[] objects() {
            return new Object[] {new ScriptVec3(4.0, 5.0, 6.0), "text"};
        }

        public File[] files() {
            return new File[0];
        }
    }

    private static Object eval(String code) {
        try (Context cx = new Script.CustomContextFactory().enterContext()) {
            var scope = cx.initSafeStandardObjects();
            ScriptableObject.putProperty(scope, "source", Context.javaToJS(new Source(), scope));
            ScriptableObject.putProperty(scope, "given", Context.javaToJS(new Source().vectors(), scope));
            return cx.evaluateString(scope, code, "test", 1, null);
        }
    }

    @Test
    void readsArraysOfAllowedClasses() {
        assertEquals(3.0, Context.toNumber(eval("given[0].z")));
        assertEquals(2.0, Context.toNumber(eval("source.vectors()[0].y")));
        assertEquals(1.0, Context.toNumber(eval("source.vectors().length")));
        assertEquals(4.0, Context.toNumber(eval("source.objects()[0].x")));
        assertEquals("text", Context.toString(eval("source.objects()[1]")));
    }

    @Test
    void refusesArraysOfOtherClasses() {
        assertThrows(EvaluatorException.class, () -> eval("source.files()"));
    }
}
