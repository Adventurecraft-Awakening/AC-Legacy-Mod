package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.dom.ExceptionNode;
import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleNode;
import dev.adventurecraft.awakening.dom.StyleRule;
import org.mozilla.javascript.JavaScriptException;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;

/**
 * A node showing an error in a script, also one of its syntax or a value that it throws.
 * It only shows the message, which starts with the name that JavaScript gives the error.
 */
public final class EcmaErrorNode extends ExceptionNode {

    private final boolean hasJavaFrames;

    /** @param hasJavaFrames whether the log gets the frames of Java too, and not only the calls between scripts */
    public EcmaErrorNode(RhinoException exception, boolean hasJavaFrames) {
        super(exception);
        this.hasJavaFrames = hasJavaFrames;
    }

    /**
     * For a chat message, which also logs the exception with the calls between scripts.
     *
     * @param ex also one that isn't from a script, such as when its file can't be read
     */
    public static Node describe(Exception ex, boolean hasJavaFrames) {
        var node = ex instanceof RhinoException error ? new EcmaErrorNode(error, hasJavaFrames) : new ExceptionNode(ex);
        return new StyleNode(node, StyleRule.of(Style.COLOR, CodeColors.ERROR));
    }

    public @Override String stackTrace() {
        if (this.hasJavaFrames) {
            return super.stackTrace();
        }
        String trace = ((RhinoException) this.exception()).getScriptStackTrace();
        if (trace.isEmpty() && this.exception() instanceof JavaScriptException thrown) {
            trace = getStack(thrown.getValue());
        }
        return trace.stripTrailing();
    }

    /** Where a script made an error. One in a promise is only thrown later, outside of any script. */
    private static String getStack(Object value) {
        try {
            return value instanceof Scriptable object && object.getClassName().equals("Error") &&
                ScriptableObject.getProperty(object, "stack") instanceof String stack ? stack : "";
        }
        catch (RhinoException ex) {
            return ""; // A script can make its own stack, which may fail. The error itself matters more.
        }
    }

    public @Override Walk display(Formatter f) {
        return f.write(this.exception().getMessage());
    }
}
