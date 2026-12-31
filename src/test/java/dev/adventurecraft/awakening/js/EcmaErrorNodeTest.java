package dev.adventurecraft.awakening.js;

import org.junit.jupiter.api.Test;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.JavaScriptException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EcmaErrorNodeTest {

    /** As for one in a promise, which only comes out after the script. */
    @Test
    void logsWhereAnErrorWasMade() {
        try (var cx = Context.enter()) {
            cx.setInterpretedMode(true);
            Object error = cx.evaluateString(cx.initSafeStandardObjects(), "\nnew TypeError('lost')", "test", 1, null);
            var node = new EcmaErrorNode(new JavaScriptException(error, null, 0), false);
            assertEquals("at test:2", node.stackTrace().strip());
        }
    }

    @Test
    void keepsAnErrorWhoseStackFails() {
        try (var cx = Context.enter()) {
            cx.setInterpretedMode(true);
            Object error = cx.evaluateString(cx.initSafeStandardObjects(),
                "Object.defineProperty(new Error('real'), 'stack', {get: function() { nope.x; }})", "test", 1, null);
            var node = new EcmaErrorNode(new JavaScriptException(error, null, 0), false);
            assertEquals("", node.stackTrace());
            assertEquals("Error: real", node.getString());
        }
    }
}
