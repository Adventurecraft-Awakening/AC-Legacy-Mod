package dev.adventurecraft.awakening.js;

import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;

/** Reaches the frames of Rhino's interpreter. Their class is private, so a mixin can't name the types of its fields. */
public final class InterpreterFrames {

    /** The caller in the same script. */
    private static final Field PARENT;
    /** The last frame of the script around this one. */
    private static final Field OUTER;

    static {
        try {
            Class<?> frame = Class.forName("org.mozilla.javascript.Interpreter$CallFrame");
            PARENT = frame.getDeclaredField("parentFrame");
            OUTER = frame.getDeclaredField("previousInterpreterFrame");
            PARENT.setAccessible(true);
            OUTER.setAccessible(true);
        }
        catch (ReflectiveOperationException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private InterpreterFrames() {
    }

    /** Makes the frames of a script forget the script around it, which only the traces of errors need. */
    public static void detach(@Nullable Object frame) {
        try {
            for (; frame != null; frame = PARENT.get(frame)) {
                OUTER.set(frame, null);
            }
        }
        catch (IllegalAccessException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
