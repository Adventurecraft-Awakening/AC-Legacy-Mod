package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.script.ScopePersistent;
import dev.adventurecraft.awakening.text.LayoutFormatter;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.*;
import org.mozilla.javascript.ast.*;

import java.lang.reflect.Array;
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

    private static final int MAX_STRING_LENGTH = 40;

    /** How many objects deep a result is shown. Also ends the walk through an object that contains itself. */
    private static final int MAX_RESULT_DEPTH = 4;
    /** How many items of one object or array are shown, as in the SNBT of vanilla. */
    private static final int MAX_RESULT_ITEMS = 128;
    /** After how many chars no more items are shown. Also the most chars of a single value. */
    private static final int MAX_RESULT_LENGTH = 2000;

    private static final int DARK = CodeColors.COMMENT;
    /** Stands for the items that are left out. */
    private static final String FOLDED = "<...>";

    private final Context context;
    private final Scriptable scope;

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

    private static void writeType(Formatter out, TypeLabel type) {
        CodeColors.write(out, type.name(), type.color());
    }

    /** Tells that a function can be called in more ways than the one shown. */
    public static String describeOverloads(int count) {
        return count <= 1 ? "" : " (+" + (count - 1) + ")";
    }

    private static boolean isIdentifier(String name) {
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

    private static List<Signature> findSignatures(Object function) {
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

    /** Writes a value without its contents. */
    private static void writeValue(Formatter out, @Nullable Object value) {
        if (value instanceof NativeJavaClass type) {
            CodeColors.write(out, "class", CodeColors.KEYWORD);
            out.write(" ");
            writeType(out, TypeLabel.of(type.getClassObject()));
            return;
        }
        if (value instanceof Function) {
            List<Signature> signatures = findSignatures(value);
            if (signatures.isEmpty()) {
                CodeColors.write(out, "function", CodeColors.CLOSURE);
            }
            else {
                signatures.getFirst().write(out);
                out.write(describeOverloads(signatures.size()));
            }
            return;
        }
        if (value instanceof Wrapper wrapper) {
            value = wrapper.unwrap();
        }
        switch (value) {
            case null -> CodeColors.write(out, "null", CodeColors.KEYWORD);
            case Object nothing when Undefined.isUndefined(nothing) ->
                CodeColors.write(out, "undefined", CodeColors.KEYWORD);
            case CharSequence string -> CodeColors.write(out, quote(string), CodeColors.STRING);
            case Number number -> CodeColors.write(out, cut(Context.toString(number)), CodeColors.NUMBER);
            case Boolean bool -> CodeColors.write(out, bool.toString(), CodeColors.KEYWORD);
            case NativeArray array -> writeLength(out, array.getLength());
            case Scriptable object -> {
                out.write("{");
                // A proxy that was revoked fails to give its class.
                writeType(out, TypeLabel.ofScript(RhinoInternals.isProxy(object) ? "Proxy" : object.getClassName()));
                out.write("}");
            }
            case Object array when array.getClass().isArray() -> {
                writeType(out, TypeLabel.of(array.getClass().getComponentType()));
                writeLength(out, Array.getLength(array));
            }
            default -> {
                String text = value.toString();
                // Object's own toString only gives the full class name and a hash.
                if (text.startsWith(value.getClass().getName() + "@")) {
                    writeType(out, TypeLabel.of(value.getClass()));
                }
                else {
                    out.write(cut(text));
                }
            }
        }
    }

    private static void writeLength(Formatter out, long length) {
        out.write("[");
        CodeColors.write(out, Long.toString(length), CodeColors.NUMBER);
        out.write("]");
    }

    private static String cut(String text) {
        return text.length() > MAX_RESULT_LENGTH ? text.substring(0, MAX_RESULT_LENGTH) + "..." : text;
    }

    private static String quote(CharSequence text) {
        return quote(text, MAX_STRING_LENGTH);
    }

    private static String quote(CharSequence text, int maxLength) {
        boolean isLong = text.length() > maxLength;
        String start = isLong ? text.subSequence(0, maxLength) + "..." : text.toString();
        return '"' + start.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + '"';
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
            new ContentsWriter(out, true).write(value, 0);
        }
        return out.build();
    }

    /** Writes a value with its contents. Items past the limits are left out, but each bracket is closed. */
    private final class ContentsWriter {

        private final LayoutFormatter out;
        private final boolean canRun;

        /** @param canRun whether a {@code toString} of a script may run */
        ContentsWriter(LayoutFormatter out, boolean canRun) {
            this.out = out;
            this.canRun = canRun;
        }

        /** @return false if there is no more room, which is marked in the text */
        private boolean startItem(int index) {
            if (index > 0) {
                this.out.write(", ");
            }
            if (index < MAX_RESULT_ITEMS && this.out.length() < MAX_RESULT_LENGTH) {
                return true;
            }
            CodeColors.write(this.out, FOLDED, DARK);
            return false;
        }

        private void writeName(String name) {
            CodeColors.write(this.out, cut(name), CodeColors.PROPERTY);
            this.out.write(": ");
        }

        void write(@Nullable Object value, int depth) {
            var inspector = ScopeInspector.this;
            Object array = value instanceof NativeJavaArray wrapper ? wrapper.unwrap() : null;
            if (value == Scriptable.NOT_FOUND) {
                CodeColors.write(this.out, "getter", DARK);
            }
            else if (RhinoInternals.isProxy(value)) {
                writeValue(this.out, value);
            }
            else if (value instanceof NativeArray items && depth < MAX_RESULT_DEPTH) {
                this.out.write("[");
                for (int i = 0; i < items.getLength() && this.startItem(i); i++) {
                    this.write(items.has(i, items) ? inspector.read(items, i) : Undefined.instance, depth + 1);
                }
                this.out.write("]");
            }
            else if (array != null && depth < MAX_RESULT_DEPTH) {
                this.out.write("[");
                for (int i = 0; i < Array.getLength(array) && this.startItem(i); i++) {
                    this.write(Context.javaToJS(Array.get(array, i), inspector.scope), depth + 1);
                }
                this.out.write("]");
            }
            else if (value instanceof NativeObject object && depth < MAX_RESULT_DEPTH) {
                Object[] ids = object.getIds();
                this.out.write("{");
                for (int i = 0; i < ids.length && this.startItem(i); i++) {
                    String name = ids[i].toString();
                    this.writeName(isIdentifier(name) || ids[i] instanceof Integer ? name : quote(name));
                    Object item = ids[i] instanceof Integer index
                        ? inspector.read(object, index)
                        : inspector.read(object, name);
                    this.write(item, depth + 1);
                }
                this.out.write("}");
            }
            else if (value instanceof Wrapper wrapper && wrapper.unwrap() instanceof ScopePersistent data &&
                depth < MAX_RESULT_DEPTH) {
                this.out.write("{");
                int i = 0;
                for (var field : ScopePersistent.fieldsOf(data).entrySet()) {
                    if (!this.startItem(i++)) {
                        break;
                    }
                    this.writeName(field.getKey());
                    this.write(Context.javaToJS(field.getValue(), inspector.scope), depth + 1);
                }
                this.out.write("} ");
                writeType(this.out, TypeLabel.of(data.getClass()));
                // Two vectors can look the same without being the same object.
                CodeColors.write(this.out, "@" + Integer.toHexString(System.identityHashCode(data)), DARK);
            }
            else {
                String type = this.canRun && value instanceof ScriptableObject object ? object.getClassName() : "";
                switch (type) {
                    case "Date" -> this.out.write(cut(Context.toString(value)));
                    case "Error" -> CodeColors.write(this.out, cut(Context.toString(value)), CodeColors.ERROR);
                    case "RegExp" -> CodeColors.write(this.out, cut(Context.toString(value)), CodeColors.REGEXP);
                    default -> writeValue(this.out, value);
                }
            }
        }
    }
}
