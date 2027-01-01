package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.script.ScopePersistent;
import dev.adventurecraft.awakening.text.LayoutFormatter;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.*;

import java.lang.reflect.Array;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;

/** Writes a value with its contents. Items past the limits are left out, but each bracket is closed. */
final class ContentsWriter {

    private static final int MAX_STRING_LENGTH = 40;

    /** How many objects deep a result is shown. */
    private static final int MAX_RESULT_DEPTH = 4;
    /** How many items of one object or array are shown, as in the SNBT of vanilla. */
    private static final int MAX_RESULT_ITEMS = 128;
    /** After how many chars no more items are shown. Also the most chars of a single value. */
    private static final int MAX_RESULT_LENGTH = 2000;

    private static final int DARK = CodeColors.COMMENT;
    /** Stands for the items that are left out. */
    private static final String FOLDED = "<...>";
    /** Stands for an object inside itself. */
    private static final String CIRCULAR = "[Circular]";

    /** Not safe to share between threads, but values are only written on the one that runs the scripts. */
    private static final DecimalFormat SCIENTIFIC = createScientificFormat();

    private final ScopeInspector inspector;
    private final LayoutFormatter out;
    private final boolean isPreview;
    /** The objects around the current value and itself, by their depth. */
    private final Object[] path = new Object[MAX_RESULT_DEPTH + 1];

    /**
     * @param isPreview whether it is shown while typing: no {@code toString} of a script may run then
     */
    ContentsWriter(ScopeInspector inspector, LayoutFormatter out, boolean isPreview) {
        this.inspector = inspector;
        this.out = out;
        this.isPreview = isPreview;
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

    private void writeName(String name, int color) {
        CodeColors.write(this.out, cut(name), color);
        this.out.write(": ");
    }

    void write(@Nullable Object value, int depth) {
        this.path[depth] = value instanceof Wrapper wrapper ? wrapper.unwrap() : value;
        for (int i = 0; i < depth; i++) {
            if (this.path[i] == this.path[depth]) {
                CodeColors.write(this.out, CIRCULAR, DARK);
                return;
            }
        }
        this.writeContents(value, depth);
    }

    private void writeContents(@Nullable Object value, int depth) {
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
                this.write(items.has(i, items) ? this.inspector.read(items, i) : Undefined.instance, depth + 1);
            }
            this.out.write("]");
        }
        else if (array != null && depth < MAX_RESULT_DEPTH) {
            this.out.write("[");
            for (int i = 0; i < Array.getLength(array) && this.startItem(i); i++) {
                this.write(Context.javaToJS(Array.get(array, i), this.inspector.scope), depth + 1);
            }
            this.out.write("]");
        }
        else if (value instanceof NativeObject object && depth < MAX_RESULT_DEPTH) {
            Object[] ids = object.getIds();
            this.out.write("{");
            for (int i = 0; i < ids.length && this.startItem(i); i++) {
                String name = ids[i].toString();
                if (ids[i] instanceof Integer index) {
                    this.writeName(name, CodeColors.PROPERTY);
                    this.write(this.inspector.read(object, index), depth + 1);
                }
                else {
                    int color = ScopeInspector.colorOfMember(object, name);
                    this.writeName(ScopeInspector.isIdentifier(name) ? name : quote(name), color);
                    this.write(this.inspector.read(object, name), depth + 1);
                }
            }
            this.out.write("}");
        }
        else if (value instanceof Wrapper wrapper && wrapper.unwrap() instanceof ScopePersistent data &&
            depth < MAX_RESULT_DEPTH) {
            if (depth == 0) {
                ScopeInspector.writeType(this.out, TypeLabel.of(data.getClass()));
                this.out.write(" ");
            }
            this.out.write("{");
            int i = 0;
            for (var field : ScopePersistent.fieldsOf(data).entrySet()) {
                if (!this.startItem(i++)) {
                    break;
                }
                this.writeName(field.getKey(), CodeColors.PROPERTY);
                this.write(Context.javaToJS(field.getValue(), this.inspector.scope), depth + 1);
            }
            this.out.write("}");
        }
        else if (depth > 0 && (value instanceof Double || value instanceof Float)) { // One on its own is exact.
            CodeColors.write(this.out, shorten(((Number) value).doubleValue()), CodeColors.NUMBER);
        }
        else {
            String type = !this.isPreview && value instanceof ScriptableObject object ? object.getClassName() : "";
            switch (type) {
                case "Date" -> this.out.write(cut(Context.toString(value)));
                case "Error" -> CodeColors.write(this.out, cut(Context.toString(value)), CodeColors.ERROR);
                case "RegExp" -> CodeColors.write(this.out, cut(Context.toString(value)), CodeColors.REGEXP);
                default -> writeValue(this.out, value);
            }
        }
    }

    private static DecimalFormat createScientificFormat() {
        var symbols = DecimalFormatSymbols.getInstance(Locale.ROOT);
        symbols.setExponentSeparator("e"); // As in JavaScript.
        return new DecimalFormat("0.###E0", symbols);
    }

    /** Rounds to 3 decimals. Those below 0.01 would lose most digits, and look like {@code 1.4e-3}. */
    private static String shorten(double value) {
        if (value == Math.rint(value)) {
            return Context.toString(value); // Also large numbers, which could overflow below.
        }
        if (Math.abs(value) < 0.01) {
            return SCIENTIFIC.format(value);
        }
        return Context.toString(Math.rint(value * 1000) / 1000);
    }

    /** Writes a value without its contents. */
    static void writeValue(Formatter out, @Nullable Object value) {
        if (value instanceof Function) {
            TypeLabel type = ScopeInspector.findConstructedType(value, "");
            writeFunction(out, type, !type.isEmpty(), ScopeInspector.findSignatures(value));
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
            case NativeArray array -> writeCount(out, "[", array.getLength(), " items]");
            case NativeObject object -> writeCount(out, "{", object.getIds().length, " keys}");
            case ScriptableObject object when ScopeInspector.isNamespace(object) ->
                writeCount(out, "{", object.getAllIds().length, " members}");
            case Scriptable object -> {
                // A proxy that was revoked fails to give its class.
                String name = RhinoInternals.isProxy(object) ? "Proxy" : object.getClassName();
                ScopeInspector.writeType(out, TypeLabel.ofScript(name));
            }
            case Object array when array.getClass().isArray() -> {
                ScopeInspector.writeType(out, TypeLabel.of(array.getClass().getComponentType()));
                writeCount(out, "[", Array.getLength(array), " items]");
            }
            default -> {
                String text = value.toString();
                // Object's own toString only gives the full class name and a hash.
                if (text.startsWith(value.getClass().getName() + "@")) {
                    ScopeInspector.writeType(out, TypeLabel.of(value.getClass()));
                }
                else {
                    out.write(cut(text));
                }
            }
        }
    }

    /**
     * Writes the first way to call a function, and how many more there are.
     *
     * @param type what the function is the constructor of, or empty
     * @param showsType whether to write the name of that type
     */
    static void writeFunction(
        Formatter out,
        TypeLabel type,
        boolean showsType,
        List<ScopeInspector.Signature> signatures
    ) {
        if (!type.isEmpty()) {
            CodeColors.write(out, "class", CodeColors.KEYWORD);
            if (showsType) {
                out.write(" ");
                ScopeInspector.writeType(out, type);
            }
            if (!signatures.isEmpty()) {
                signatures.getFirst().write(out);
            }
        }
        else if (!signatures.isEmpty()) {
            CodeColors.write(out, "ƒ", CodeColors.CLOSURE); // As in the consoles of browsers.
            signatures.getFirst().write(out);
        }
        else {
            CodeColors.write(out, "function", CodeColors.CLOSURE);
        }
        out.write(ScopeInspector.describeOverloads(signatures.size()));
    }

    private static void writeCount(Formatter out, String open, long count, String close) {
        out.write(open);
        CodeColors.write(out, Long.toString(count), CodeColors.NUMBER);
        out.write(close);
    }

    private static String cut(String text) {
        return text.length() > MAX_RESULT_LENGTH ? text.substring(0, MAX_RESULT_LENGTH) + "..." : text;
    }

    private static String quote(CharSequence text) {
        return quote(text, MAX_STRING_LENGTH);
    }

    static String quote(CharSequence text, int maxLength) {
        boolean isLong = text.length() > maxLength;
        String start = isLong ? text.subSequence(0, maxLength) + "..." : text.toString();
        return '"' + start.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + '"';
    }
}
