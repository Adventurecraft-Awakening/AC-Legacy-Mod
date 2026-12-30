package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.script.Script;
import org.mozilla.javascript.Callable;

/**
 * The name of a type, in the color of its kind.
 *
 * @param name empty if the type isn't known
 */
public record TypeLabel(String name, int color) {

    public static final TypeLabel NONE = new TypeLabel("", 0);

    private static final String API_PREFIX = "Script";

    /**
     * A type of Java. Arrays have the color of what is in them. Classes of the script API go without their prefix, as
     * scripts know them: ScriptVec3 is Vec3 there.
     */
    public static TypeLabel of(Class<?> type) {
        Class<?> item = type;
        while (item.isArray()) {
            item = item.getComponentType();
        }
        String name = type.getSimpleName();
        // Script itself has nothing after the prefix.
        boolean isApi = item != Script.class && item.getPackageName().equals(Script.class.getPackageName());
        if (isApi && name.startsWith(API_PREFIX)) {
            name = name.substring(API_PREFIX.length());
        }
        return new TypeLabel(name, colorOf(item));
    }

    private static int colorOf(Class<?> type) {
        if (type == void.class) {
            return CodeColors.KEYWORD; // Like undefined, which is what a script gets.
        }
        // Their wrappers and text are primitives to scripts.
        if (type.isPrimitive() || Number.class.isAssignableFrom(type) || type == Boolean.class ||
            type == Character.class || type == String.class) {
            return CodeColors.PRIMITIVE;
        }
        if (Callable.class.isAssignableFrom(type) || type.isAnnotationPresent(FunctionalInterface.class)) {
            return CodeColors.CLOSURE;
        }
        return type.isInterface() ? CodeColors.INTERFACE : CodeColors.CLASS;
    }

    /** A type of JavaScript, such as Array. */
    public static TypeLabel ofScript(String name) {
        return new TypeLabel(
            name, switch (name) {
                case "String", "Number", "Boolean", "BigInt", "Symbol" -> CodeColors.PRIMITIVE;
                case "Function" -> CodeColors.CLOSURE;
                default -> CodeColors.CLASS;
            }
        );
    }

    public boolean isEmpty() {
        return this.name.isEmpty();
    }

    public @Override String toString() {
        return this.name;
    }
}
