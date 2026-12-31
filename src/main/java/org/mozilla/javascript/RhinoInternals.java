package org.mozilla.javascript;

import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.ast.ObjectProperty;

import java.lang.reflect.Executable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * The parts of Rhino that code suggestions and highlighting need but that it keeps package-private, which is why
 * this class is in Rhino's package.
 */
public final class RhinoInternals {

    private RhinoInternals() {
    }

    /** Whether a word is a keyword, or reserved to become one. */
    public static boolean isKeyword(String word) {
        return TokenStream.isKeyword(word, Context.VERSION_ECMASCRIPT, false);
    }

    /** Whether reading anything of the object, even its prototype, may run script code. */
    public static boolean isProxy(Object object) {
        return object instanceof NativeProxy;
    }

    /** The Java type of a wrapper that was made with a type but no object, or null for any other object. */
    public static @Nullable Class<?> getTypeWithoutInstance(Object object) {
        return object instanceof NativeJavaObject java && java.unwrap() == null ? java.staticType.asClass() : null;
    }

    /** Removes the properties of a Java class that have neither a getter nor a setter. */
    public static void dropUnusableProperties(Map<String, ?> properties) {
        properties.values().removeIf(value ->
            value instanceof BeanProperty property && property.getter == null && property.setter == null);
    }

    /** The Java methods that a function stands for, or none if it isn't from Java. */
    public static List<Executable> getOverloads(@Nullable Object function) {
        var overloads = new ArrayList<Executable>();
        if (function instanceof NativeJavaMethod method) {
            for (MemberBox box : method.methods) {
                overloads.add(box.isMethod() ? box.method() : box.ctor());
            }
        }
        return overloads;
    }

    /** The name of a function that comes with Rhino, or null if it isn't one. */
    public static @Nullable String getBuiltInName(@Nullable Object function) {
        boolean isBuiltIn = function instanceof LambdaFunction || function instanceof IdFunctionObject;
        return isBuiltIn ? ((BaseFunction) function).getFunctionName() : null;
    }

    /**
     * Whether a function is meant to be called with {@code new}. Most functions of scripts can be, so those only count if
     * their prototype was changed, for example to add a method.
     *
     * @param function one without a getter for its prototype, as that would run
     */
    public static boolean isConstructor(BaseFunction function) {
        if (!function.has("prototype", function)) {
            return function instanceof LambdaConstructor; // Proxy has no prototype.
        }
        return getBuiltInName(function) != null ||
            function.get("prototype", function) instanceof ScriptableObject prototype && !isProxy(prototype) &&
                !Arrays.equals(prototype.getAllIds(), new Object[] {"constructor"});
    }

    /**
     * The names of a function's parameters, or null if it is a function of Java. Those of Rhino get made-up names, as
     * it only knows how many there are, and not whether a function takes more, like {@code Math.max}.
     */
    public static @Nullable List<String> getParameterNames(Object function) {
        if (getBuiltInName(function) != null) {
            return IntStream.range(0, ((BaseFunction) function).getLength()).mapToObj(i -> "a" + i).toList();
        }
        if (!(function instanceof JSFunction script)) {
            return null;
        }
        var names = new ArrayList<String>();
        for (int i = 0; i < script.getParamCount(); i++) {
            names.add(script.getParamOrVarName(i));
        }
        return names;
    }

    /** The name or index of a property in an object literal, or null if it is calculated. */
    public static @Nullable Object getPropertyKey(ObjectProperty property) {
        return Parser.getPropKey(property.getKey());
    }
}
