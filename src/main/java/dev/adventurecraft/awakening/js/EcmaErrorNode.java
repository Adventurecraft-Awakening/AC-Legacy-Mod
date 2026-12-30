package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.dom.ExceptionNode;
import dev.adventurecraft.awakening.dom.Formatter;
import org.mozilla.javascript.RhinoException;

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

    public @Override String stackTrace() {
        return this.hasJavaFrames
            ? super.stackTrace()
            : ((RhinoException) this.exception()).getScriptStackTrace().stripTrailing();
    }

    public @Override Walk display(Formatter f) {
        return f.write(this.exception().getMessage());
    }
}
