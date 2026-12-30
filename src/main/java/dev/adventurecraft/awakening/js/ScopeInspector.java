package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.text.LayoutFormatter;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.*;
import org.mozilla.javascript.ast.*;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Finds out what the names and expressions of a script stand for, without running any code that could change something.
 * <p>
 * The result of a call to Java is known by its declared type, and that of a call to a script isn't known. The only
 * code that runs are the getters of Java objects, which only read ({@code ScriptGetterTest} checks their own code), and
 * the functions of JavaScript itself that {@link SafeEvaluator} allows. Getters and proxies made by scripts are left
 * alone.
 * <p>
 * Use it on the thread that runs the scripts, since Rhino's objects aren't safe to read while a script changes them.
 */
public final class ScopeInspector {

    /** Parameter names that decompilers and compilers make up. */
    private static final Pattern MADE_UP_NAME = Pattern.compile("(var|arg)\\d+");

    private final Context context;
    final Scriptable scope;

    public ScopeInspector(Context context, Scriptable scope) {
        this.context = context;
        this.scope = scope;
    }

    /** One of the type and the name can be empty, if it isn't known. */
    public record Parameter(TypeLabel type, String name) {

        void write(Formatter out) {
            CodeColors.write(out, this.type.name(), this.type.color());
            out.write(this.spacedName());
        }

        private String spacedName() {
            return this.type.isEmpty() || this.name.isEmpty() ? this.name : " " + this.name;
        }

        public @Override String toString() {
            return (this.type + " " + this.name).trim();
        }
    }

    /** How to call a function. The result is empty if it isn't known. */
    public record Signature(List<Parameter> parameters, TypeLabel result) {

        /** For example "(String type, double x): Entity". */
        void write(Formatter out) {
            out.write("(");
            for (int i = 0; i < this.parameters.size(); i++) {
                out.write(i == 0 ? "" : ", ");
                this.parameters.get(i).write(out);
            }
            out.write(this.result.isEmpty() ? ")" : "): ");
            writeType(out, this.result);
        }

        public @Override String toString() {
            var out = newLayout();
            this.write(out);
            return out.build().text();
        }
    }

    private static LayoutFormatter newLayout() {
        return new LayoutFormatter(StyleSchema.DRAWN);
    }

    static void writeType(Formatter out, TypeLabel type) {
        CodeColors.write(out, type.name(), type.color());
    }

    /** Tells that a function can be called in more ways than the one shown. */
    public static String describeOverloads(int count) {
        return count <= 1 ? "" : " (+" + (count - 1) + ")";
    }

    static boolean isIdentifier(String name) {
        return !name.isEmpty() &&
            (Character.isUnicodeIdentifierStart(name.charAt(0)) || name.charAt(0) == '$' || name.charAt(0) == '_') &&
            name.chars().allMatch(ch -> Character.isUnicodeIdentifierPart(ch) || ch == '$');
    }

    /** Whether the name is an object or class that the game gives to scripts. */
    public boolean isFromGame(String name) {
        return this.read(ScriptableObject.getTopLevelScope(this.scope), name) instanceof NativeJavaObject;
    }

    /**
     * Reads a property.
     *
     * @return {@link Scriptable#NOT_FOUND} if there is none, or if only a script can tell its value
     */
    Object read(Scriptable object, String name) {
        Scriptable holder = findHolder(object, name);
        boolean isReadable = holder != null && !RhinoInternals.isProxy(holder) && !hasGetter(holder, name, 0);
        return isReadable ? readOwn(holder, name, object) : Scriptable.NOT_FOUND;
    }

    /** Finds the object or the prototype of it that has the property. That may be a proxy, as only it can tell. */
    private static @Nullable Scriptable findHolder(Scriptable object, String name) {
        Scriptable link = object;
        while (link != null && !RhinoInternals.isProxy(link) && !link.has(name, link)) {
            link = link.getPrototype();
        }
        return link;
    }

    Object read(Scriptable object, int index) {
        if (RhinoInternals.isProxy(object) || !object.has(index, object) || hasGetter(object, null, index)) {
            return Scriptable.NOT_FOUND;
        }
        return object.get(index, object);
    }

    private static Object readOwn(Scriptable owner, String name, Scriptable object) {
        try {
            return owner.get(name, object);
        }
        catch (RhinoException ex) {
            if (owner instanceof NativeJavaObject) {
                return Scriptable.NOT_FOUND; // A getter of Java failed, such as one of an object that is gone.
            }
            throw ex;
        }
    }

    private static boolean hasGetter(Scriptable owner, @Nullable String name, int index) {
        if (owner instanceof ScriptableObject object) {
            Object getter = object.getGetterOrSetter(name, index, object, false);
            return getter != null && !Undefined.isUndefined(getter);
        }
        return false;
    }

    static List<Signature> findSignatures(Object function) {
        List<String> names = RhinoInternals.getParameterNames(function);
        if (names != null) {
            var parameters = names.stream().map(name -> new Parameter(TypeLabel.NONE, name)).toList();
            return List.of(new Signature(parameters, TypeLabel.NONE));
        }
        List<Executable> overloads = function instanceof NativeJavaClass type
            ? List.of(type.getClassObject().getConstructors())
            : RhinoInternals.getOverloads(function);
        var signatures = new ArrayList<Signature>();
        for (Executable overload : overloads) {
            var parameters = new ArrayList<Parameter>();
            for (var parameter : overload.getParameters()) {
                var type = TypeLabel.of(parameter.getType());
                boolean isNamed = parameter.isNamePresent() && !MADE_UP_NAME.matcher(parameter.getName()).matches();
                parameters.add(new Parameter(type, isNamed ? parameter.getName() : ""));
            }
            var result = TypeLabel.of(
                overload instanceof Method method ? method.getReturnType() : overload.getDeclaringClass());
            signatures.add(new Signature(parameters, result));
        }
        // Reflection has no fixed order.
        signatures.sort((a, b) -> a.parameters.size() != b.parameters.size()
            ? Integer.compare(a.parameters.size(), b.parameters.size())
            : a.toString().compareTo(b.toString()));
        return signatures;
    }

    /**
     * Shows what a script returned: objects and arrays with their contents, functions with their code, and text in full.
     * It doesn't run getters of scripts, but may run a {@code toString} of one.
     *
     * @throws RhinoException if that failed
     */
    public TextLayout describeResult(@Nullable Object value) {
        var out = newLayout();
        if (value instanceof BaseFunction) {
            CodeHighlighter.highlight(CodeTree.parse(Context.toString(value).trim()), this::isFromGame, out);
        }
        else if ((value instanceof Wrapper wrapper ? wrapper.unwrap() : value) instanceof CharSequence string) {
            // As it is, so that lines stay lines.
            CodeColors.write(out, "\"" + string + "\"", CodeColors.STRING);
        }
        else {
            new ContentsWriter(this, out, true).write(value, 0);
        }
        return out.build();
    }
}
