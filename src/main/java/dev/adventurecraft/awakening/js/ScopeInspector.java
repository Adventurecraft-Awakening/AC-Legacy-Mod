package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.script.ScopePersistent;
import dev.adventurecraft.awakening.script.Script.CustomContextFactory;
import dev.adventurecraft.awakening.text.LayoutFormatter;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.*;
import org.mozilla.javascript.ast.*;
import org.mozilla.javascript.lc.type.TypeInfoFactory;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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

    /** Members that every Java object has and that are of no use to scripts. {@code wait} would freeze the game. */
    private static final Set<String> HIDDEN_JAVA_MEMBERS =
        Set.of("class", "getClass", "notify", "notifyAll", "wait", "hashCode", "equals");

    /** Parameter names that decompilers and compilers make up. */
    private static final Pattern MADE_UP_NAME = Pattern.compile("(var|arg)\\d+");

    /** How many chars of text are shown while typing. Wide screens have room for a few hundred. */
    private static final int MAX_PREVIEW_LENGTH = 500;

    private static final int DARK = CodeColors.COMMENT;

    private final Context context;
    final Scriptable scope;
    private final SafeEvaluator evaluator;

    public ScopeInspector(Context context, Scriptable scope) {
        this.context = context;
        this.scope = scope;
        this.evaluator = new SafeEvaluator(context, scope, this);
    }

    /**
     * What is known about an expression: its value, or else only its Java type.
     *
     * @param value never null or undefined, as those have no members
     * @param isExample whether the value only has the same members as the real one, which isn't known
     */
    private record Known(@Nullable Object value, @Nullable Class<?> type, boolean isExample) {

        static @Nullable Known ofValue(@Nullable Object value) {
            return of(value, false);
        }

        static @Nullable Known ofExample(@Nullable Object value) {
            return of(value, true);
        }

        private static @Nullable Known of(@Nullable Object value, boolean isExample) {
            boolean isNothing = value == null || value == Scriptable.NOT_FOUND || Undefined.isUndefined(value);
            return isNothing ? null : new Known(value, null, isExample);
        }

        static @Nullable Known ofType(Class<?> type) {
            return type == void.class ? null : new Known(null, type, true);
        }
    }

    /**
     * A name that can be suggested.
     *
     * @param distance how far it is from what was asked for: more for inherited and built-in names
     * @param owner what {@link #describe} reads it from, or null for a name that is only known from the text
     * @param isExample whether the owner only has the same members as the real one, but not their values
     */
    public record Member(String name, int distance, @Nullable Scriptable owner, boolean isExample) {
    }

    /**
     * What a member is.
     *
     * @param nameColor the color of its name, or 0 if it has none
     * @param detail how to call it, or its value; empty if neither is known
     * @param overloads the end of the detail for each way to call it, from the parameters on; empty for other values
     */
    public record Description(int nameColor, TextLayout detail, List<TextLayout> overloads) {
        static final Description NONE = new Description(0, newLayout().build());

        Description(int nameColor, TextLayout detail) {
            this(nameColor, detail, List.of());
        }
    }

    /** One of the type and the name can be empty, if it isn't known. */
    public record Parameter(TypeLabel type, String name) {

        void write(Formatter out) {
            CodeColors.write(out, this.type.name(), this.type.color());
            out.write(this.spacedName());
        }

        void writeDark(Formatter out) {
            CodeColors.write(out, this.type.name(), CodeColors.darken(this.type.color()));
            CodeColors.write(out, this.spacedName(), DARK);
        }

        private String spacedName() {
            return this.type.isEmpty() || this.name.isEmpty() ? this.name : " " + this.name;
        }

        public @Override String toString() {
            return (this.type + " " + this.name).trim();
        }
    }

    /** How to call a function. The result is empty if it isn't known, or for a constructor. */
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

        /**
         * The whole call, with all but one parameter darkened.
         *
         * @param owner the type that the function is a member of, or empty
         */
        public TextLayout highlight(TypeLabel owner, String name, int active) {
            var out = newLayout();
            writeType(out, owner);
            CodeColors.write(out, owner.isEmpty() ? "" : ".", DARK);
            CodeColors.write(out, name, CodeColors.FUNCTION);
            CodeColors.write(out, "(", DARK);
            for (int i = 0; i < this.parameters.size(); i++) {
                CodeColors.write(out, i == 0 ? "" : ", ", DARK);
                if (i == active) {
                    this.parameters.get(i).write(out);
                }
                else {
                    this.parameters.get(i).writeDark(out);
                }
            }
            CodeColors.write(out, this.result.isEmpty() ? ")" : "): ", DARK);
            writeType(out, this.result);
            return out.build();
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

    /** Lists what can be typed at the site. */
    public List<Member> findMembers(CodeSite site) {
        return switch (site.kind()) {
            case NONE -> List.of();
            case NAME -> this.listNames(site.words());
            case MEMBER -> {
                Known receiver = site.receiver() == null ? null : this.resolve(site.receiver());
                yield receiver == null ? List.of() : this.listMembers(receiver);
            }
        };
    }

    private List<Member> listNames(Set<String> words) {
        var members = new ArrayList<Member>();
        var seen = new HashSet<String>();
        for (Scriptable scope = this.scope; scope != null; scope = scope.getParentScope()) {
            if (RhinoInternals.isProxy(scope)) {
                break;
            }
            Set<Object> enumerable = new HashSet<>(Arrays.asList(scope.getIds()));
            boolean isGlobal = scope.getParentScope() == null;
            for (Object id : getAllIds(scope)) {
                if (id instanceof String name && isIdentifier(name) && seen.add(name)) {
                    // JavaScript's own names aren't enumerable.
                    int distance = !isGlobal ? 0 : enumerable.contains(name) || this.isFromGame(name) ? 1 : 2;
                    members.add(new Member(name, distance, scope, false));
                }
            }
        }
        for (String word : words) {
            if (seen.add(word)) {
                members.add(new Member(word, 0, null, false));
            }
        }
        return members;
    }

    private List<Member> listMembers(Known receiver) {
        Scriptable object = this.toObject(receiver);
        var members = new ArrayList<Member>();
        var seen = new HashSet<String>();
        int distance = 0;
        for (Scriptable link = object; link != null; link = link.getPrototype()) {
            if (RhinoInternals.isProxy(link)) {
                break;
            }
            for (Object id : getAllIds(link)) {
                if (id instanceof String name && isIdentifier(name) && seen.add(name)) {
                    boolean isHidden = link instanceof NativeJavaObject java &&
                        (HIDDEN_JAVA_MEMBERS.contains(name) || RhinoInternals.isForbiddenField(java, name));
                    if (!isHidden) {
                        members.add(new Member(name, distance, object, receiver.isExample));
                    }
                }
            }
            distance++;
        }
        return members;
    }

    /** Also those that aren't enumerable, such as the functions of Math. */
    private static Object[] getAllIds(Scriptable object) {
        return object instanceof ScriptableObject o ? o.getAllIds() : object.getIds();
    }

    static boolean isIdentifier(String name) {
        return !name.isEmpty() &&
            (Character.isUnicodeIdentifierStart(name.charAt(0)) || name.charAt(0) == '$' || name.charAt(0) == '_') &&
            name.chars().allMatch(ch -> Character.isUnicodeIdentifierPart(ch) || ch == '$');
    }

    /** Whether the name is an object or class that the game gives to scripts. */
    private boolean isFromGame(String name) {
        return this.read(ScriptableObject.getTopLevelScope(this.scope), name) instanceof NativeJavaObject;
    }

    /**
     * The color for what a name in a script stands for, or 0 if that isn't known, or if it is a variable of a script.
     */
    public int colorOf(Name name) {
        String identifier = name.getIdentifier();
        if (name.getParent() instanceof PropertyGet get && get.getProperty() == name) {
            Known target = this.resolve(get.getTarget());
            Scriptable object = target == null ? null : this.toObject(target);
            if (object == null) {
                return 0;
            }
            int color = colorOfMember(object, identifier);
            // Only a value can tell whether it is a function.
            boolean mayBeFunction = color != 0 && color != CodeColors.FUNCTION;
            Known member = mayBeFunction ? this.resolveProperty(target, identifier) : null;
            int valueColor = member == null ? 0 : this.colorOf(identifier, member.value, false);
            return valueColor == 0 ? color : valueColor;
        }
        Object value = this.evaluator.evaluate(name);
        // Not if a variable of the chat hides it.
        boolean isGlobal = this.read(ScriptableObject.getTopLevelScope(this.scope), identifier) == value;
        return this.colorOf(identifier, value, isGlobal);
    }

    /** The color of a member by how it is stored, or 0 if there is none with the name. Runs nothing. */
    static int colorOfMember(Scriptable object, String name) {
        Scriptable holder = findHolder(object, name);
        if (holder == null || RhinoInternals.isProxy(holder)) {
            return 0;
        }
        if (holder instanceof NativeJavaObject java) {
            return RhinoInternals.isJavaProperty(java, name) ? CodeColors.FUNCTION : CodeColors.PROPERTY;
        }
        if (hasGetter(holder, name, 0) || hasSetter(holder, name)) {
            return CodeColors.FUNCTION;
        }
        int constant = ScriptableObject.READONLY | ScriptableObject.PERMANENT;
        // A Java package claims to have every name, and fails to give the attributes of any.
        boolean isConstant = holder instanceof ScriptableObject owner && !(owner instanceof NativeJavaPackage) &&
            (owner.getAttributes(name) & constant) == constant &&
            !owner.getClassName().equals("String"); // The length of a text.
        return isConstant ? CodeColors.CONSTANT : CodeColors.PROPERTY;
    }

    private int colorOf(String name, @Nullable Object value, boolean isGlobal) {
        TypeLabel type = findConstructedType(value, name);
        if (!type.isEmpty() && type.name().equals(name)) {
            return type.color();
        }
        if (isGlobal && value instanceof NativeJavaObject) {
            return CodeColors.GAME;
        }
        if (value instanceof Function) {
            return CodeColors.FUNCTION;
        }
        if (!isGlobal || !this.isBuiltIn(name)) {
            return 0;
        }
        // Like their values, which are shown next to them in the list.
        return switch (value) {
            case Number _ -> CodeColors.NUMBER; // NaN and Infinity.
            case Object nothing when Undefined.isUndefined(nothing) -> CodeColors.KEYWORD;
            case Object object when isNamespace(object) -> CodeColors.INTERFACE;
            case null, default -> 0;
        };
    }

    /** Whether an object only holds functions and constants, such as Math, and isn't made by a constructor. */
    static boolean isNamespace(Object value) {
        return value instanceof ScriptableObject object && !(value instanceof NativeObject) &&
            !(value instanceof Function) && !RhinoInternals.isProxy(value) &&
            // Only Object.prototype has no prototype itself.
            object.getPrototype() instanceof Scriptable prototype && !RhinoInternals.isProxy(prototype) &&
            prototype.getPrototype() == null;
    }

    /** Whether the object or one that it inherits from is a proxy. */
    static boolean inheritsProxy(Scriptable object) {
        Scriptable link = object;
        while (link != null && !RhinoInternals.isProxy(link)) {
            link = link.getPrototype();
        }
        return link != null;
    }

    /** Whether a global name is from JavaScript itself. */
    private boolean isBuiltIn(String name) {
        // Those of JavaScript aren't enumerable, unlike the variables of scripts.
        return ScriptableObject.getTopLevelScope(this.scope) instanceof ScriptableObject global &&
            global.has(name, global) && (global.getAttributes(name) & ScriptableObject.DONTENUM) != 0;
    }

    /** An object with the members of what is known. If only the type is known, there is no instance behind it. */
    private @Nullable Scriptable toObject(Known known) {
        if (known.value != null) {
            return Context.toObject(known.value, this.scope);
        }
        Class<?> type = known.type;
        if (type == boolean.class) {
            return Context.toObject(false, this.scope);
        }
        if (type.isPrimitive()) {
            return Context.toObject(0, this.scope);
        }
        if (type.isArray()) {
            return this.context.newArray(this.scope, 0);
        }
        try {
            if (type == String.class) {
                return this.context.getWrapFactory().wrapAsJavaObject(this.context, this.scope, "", String.class);
            }
            return new NativeJavaObject(this.scope, null, TypeInfoFactory.GLOBAL.create(type));
        }
        catch (EvaluatorException ex) {
            return null; // Scripts aren't allowed to use this class.
        }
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

    /**
     * Whether the object has a {@code Symbol.toPrimitive}, or may have one. Operators and functions call it to turn the
     * object into a plain value. That of a text or a Java object can only be from a script.
     */
    static boolean hasToPrimitive(Scriptable object) {
        for (Scriptable link = object; link != null; link = link.getPrototype()) {
            if (RhinoInternals.isProxy(link) ||
                link instanceof SymbolScriptable symbols && symbols.has(SymbolKey.TO_PRIMITIVE, link)) {
                return true;
            }
        }
        return false;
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
        catch (ClassCastException ex) {
            return Scriptable.NOT_FOUND; // Rhino can't read __proto__ of objects from Java.
        }
        catch (RhinoException ex) {
            // A getter of Java failed, such as one of an object that is gone. Or one of JavaScript itself, such as the
            // length of Uint8Array.prototype, which only arrays have. Those of scripts aren't read.
            return Scriptable.NOT_FOUND;
        }
    }

    private static boolean hasGetter(Scriptable owner, @Nullable String name, int index) {
        if (owner instanceof ScriptableObject object) {
            Object getter = object.getGetterOrSetter(name, index, object, false);
            return getter != null && !Undefined.isUndefined(getter);
        }
        return false;
    }

    private static boolean hasSetter(Scriptable owner, String name) {
        return owner instanceof ScriptableObject object &&
            object.getGetterOrSetter(name, 0, object, true) instanceof Callable;
    }

    private @Nullable Known resolve(AstNode node) {
        Object value = this.evaluator.evaluate(node);
        if (value != Scriptable.NOT_FOUND && value != null) {
            return Known.ofValue(value);
        }
        // A getter that gives null now may give an object later.
        Known type = this.resolveType(node);
        return type == null && value == null ? Known.ofValue(null) : type;
    }

    /** For an expression whose value isn't known. */
    private @Nullable Known resolveType(AstNode node) {
        return switch (node) {
            case ParenthesizedExpression parens -> this.resolve(parens.getExpression());
            case TemplateLiteral ignored -> Known.ofExample("");
            case ArrayLiteral ignored -> Known.ofExample(this.context.newArray(this.scope, 0));
            case ObjectLiteral ignored -> Known.ofExample(this.context.newObject(this.scope));
            case RegExpLiteral ignored -> this.readName("RegExp") instanceof Scriptable type
                ? Known.ofExample(this.read(type, "prototype"))
                : null;
            case Assignment assignment when assignment.getType() == Token.ASSIGN -> this.resolve(assignment.getRight());
            case NewExpression creation -> this.resolveNew(creation);
            case FunctionCall call -> this.resolveCall(call);
            case PropertyGet get -> {
                Known target = this.resolve(get.getTarget());
                yield target == null ? null : this.resolveProperty(target, get.getProperty().getIdentifier());
            }
            case ElementGet get -> this.resolveElement(get);
            default -> null;
        };
    }

    Object readName(String name) {
        for (Scriptable scope = this.scope; scope != null; scope = scope.getParentScope()) {
            if (findHolder(scope, name) != null) {
                // Also if it can't be read, or this would be the value of another variable.
                return this.read(scope, name);
            }
        }
        return Scriptable.NOT_FOUND;
    }

    private @Nullable Known resolveProperty(Known target, String name) {
        Scriptable object = this.toObject(target);
        if (object == null || name.isEmpty()) {
            return null; // The name is empty where it is missing, as in "a. .b".
        }
        if (target.type == null || !(object instanceof NativeJavaObject java)) {
            return Known.of(this.read(object, name), target.isExample);
        }

        // There is no instance, so only methods can be read. Properties are known by their getter.
        Function function = findMethod(target.type, object, name);
        if (function != null) {
            return Known.ofValue(function);
        }
        Method getter = RhinoInternals.findGetter(java, name);
        if (getter != null) {
            return Known.ofType(getter.getReturnType());
        }
        for (var field : target.type.getFields()) {
            if (field.getName().equals(name)) {
                return Known.ofType(field.getType());
            }
        }
        return null;
    }

    /** Reads a method of an object without an instance, where reading a property would fail. */
    private static @Nullable Function findMethod(Class<?> type, Scriptable object, String name) {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name)) {
                return object.get(name, object) instanceof Function function ? function : null;
            }
        }
        return null;
    }

    private @Nullable Known resolveElement(ElementGet get) {
        Known target = this.resolve(get.getTarget());
        if (target == null) {
            return null;
        }
        if (target.type != null && target.type.isArray()) {
            return Known.ofType(target.type.getComponentType());
        }
        Known element = this.resolve(get.getElement());
        if (element == null) {
            return null;
        }
        if (element.value instanceof Number number && number.doubleValue() == number.intValue()) {
            Scriptable object = this.toObject(target);
            return object == null ? null : Known.of(this.read(object, number.intValue()), target.isExample);
        }
        return element.value instanceof String name ? this.resolveProperty(target, name) : null;
    }

    private @Nullable Known resolveNew(NewExpression creation) {
        Known target = this.resolve(creation.getTarget());
        if (target == null) {
            return null;
        }
        if (target.value instanceof NativeJavaClass type) {
            return Known.ofType(type.getClassObject());
        }
        if (target.value instanceof BaseFunction function) {
            return Known.ofExample(this.read(function, "prototype"));
        }
        return null;
    }

    private @Nullable Known resolveCall(FunctionCall call) {
        Known target = this.resolve(call.getTarget());
        if (target == null || target.value == null) {
            return null;
        }
        if (target.value instanceof NativeJavaClass type) {
            return Known.ofType(type.getClassObject()); // Makes an object also without "new".
        }
        Method best = null;
        for (Executable overload : RhinoInternals.getOverloads(target.value)) {
            if (overload instanceof Method method) {
                if (best == null || method.getParameterCount() == call.getArguments().size()) {
                    best = method;
                }
            }
        }
        return best == null ? null : Known.ofType(best.getReturnType());
    }

    /** The ways to call a function, or none if they aren't known. */
    public List<Signature> findSignatures(AstNode callee) {
        Known known = this.resolve(callee instanceof NewExpression creation ? creation.getTarget() : callee);
        if (known == null || known.value == null) {
            return List.of();
        }
        boolean isCallable = known.value instanceof BaseFunction || known.value instanceof NativeJavaClass;
        return isCallable ? findSignatures(known.value) : List.of();
    }

    /** The type that a function is a member of, or empty if it has none or it isn't known. */
    public TypeLabel findOwner(AstNode callee) {
        Known owner = callee instanceof PropertyGet get ? this.resolve(get.getTarget()) : null;
        if (owner == null || RhinoInternals.isProxy(owner.value)) {
            return TypeLabel.NONE;
        }
        return switch (owner.value) {
            case null -> TypeLabel.of(owner.type);
            case NativeJavaClass type -> TypeLabel.of(type.getClassObject());
            case NativeJavaObject object -> TypeLabel.of(object.unwrap().getClass());
            case BaseFunction function -> {
                // Either a type, such as Array in Array.of, or a function that isn't one, as in f.call.
                TypeLabel type = findConstructedType(function, "");
                yield type.isEmpty() ? new TypeLabel(function.getFunctionName(), CodeColors.CLOSURE) : type;
            }
            default -> {
                String name = Context.toObject(owner.value, this.scope).getClassName();
                yield name.equals("Object") ? TypeLabel.NONE : TypeLabel.ofScript(name);
            }
        };
    }

    /**
     * The type that a value is the constructor of, or empty.
     *
     * @param name what to call the type if the constructor has no name, or empty
     */
    static TypeLabel findConstructedType(@Nullable Object value, String name) {
        if (value instanceof NativeJavaClass type) {
            return TypeLabel.of(type.getClassObject());
        }
        if (value instanceof BaseFunction function && !hasGetter(function, "prototype", 0) &&
            RhinoInternals.isConstructor(function)) {
            String ownName = function.getFunctionName();
            return TypeLabel.ofScript(ownName.isEmpty() ? name : ownName);
        }
        return TypeLabel.NONE;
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
            boolean isUsable = overload instanceof Method || Arrays.stream(overload.getParameterTypes())
                .allMatch(CustomContextFactory::isVisibleToScripts);
            if (!isUsable) {
                continue; // Such as the constructor of Item that takes an ItemInstance.
            }
            var parameters = new ArrayList<Parameter>();
            for (var parameter : overload.getParameters()) {
                var type = TypeLabel.of(parameter.getType());
                boolean isNamed = parameter.isNamePresent() && !MADE_UP_NAME.matcher(parameter.getName()).matches();
                parameters.add(new Parameter(type, isNamed ? parameter.getName() : ""));
            }
            var result = overload instanceof Method method ? TypeLabel.of(method.getReturnType()) : TypeLabel.NONE;
            signatures.add(new Signature(parameters, result));
        }
        // Reflection has no fixed order.
        signatures.sort((a, b) -> a.parameters.size() != b.parameters.size()
            ? Integer.compare(a.parameters.size(), b.parameters.size())
            : a.toString().compareTo(b.toString()));
        return signatures;
    }

    public Description describe(Member member) {
        Scriptable owner = member.owner;
        if (owner == null) {
            return Description.NONE;
        }
        var detail = newLayout();
        Class<?> type = RhinoInternals.getTypeWithoutInstance(owner);
        if (type != null) {
            Function method = findMethod(type, owner, member.name);
            if (method != null) {
                return describeFunction(method, member.name, CodeColors.FUNCTION);
            }
            Known property = this.resolveProperty(Known.ofType(type), member.name);
            if (property != null && property.type != null) {
                writeType(detail, TypeLabel.of(property.type));
            }
            return new Description(colorOfMember(owner, member.name), detail.build());
        }

        boolean isGlobal = owner == ScriptableObject.getTopLevelScope(this.scope);
        int memberColor = isGlobal || owner == this.scope ? 0 : colorOfMember(owner, member.name);
        Object value = this.read(owner, member.name);
        if (value == Scriptable.NOT_FOUND || member.isExample && !(value instanceof Function)) {
            return new Description(memberColor, detail.build());
        }
        // As in the text that is typed.
        int color = this.colorOf(member.name, value, isGlobal);
        color = color == 0 ? memberColor : color;
        if (value instanceof Function) {
            return describeFunction(value, member.name, color);
        }
        if (value instanceof Wrapper wrapper && wrapper.unwrap() instanceof ScopePersistent) {
            new ContentsWriter(this, detail, true).write(value, 0); // Vectors are short enough to show their fields.
        }
        else {
            ContentsWriter.writeValue(detail, value);
        }
        return new Description(color, detail.build());
    }

    /** @param color of the name */
    private static Description describeFunction(Object function, String name, int color) {
        TypeLabel type = findConstructedType(function, name);
        boolean isTypeName = type.name().equals(name); // Then it is already in the list.
        List<Signature> signatures = findSignatures(function);
        var detail = newLayout();
        ContentsWriter.writeFunction(detail, type, !isTypeName, signatures.stream().limit(1).toList());

        var overloads = new ArrayList<TextLayout>();
        for (Signature signature : signatures) {
            var out = newLayout();
            signature.write(out);
            overloads.add(out.build());
        }
        return new Description(color, detail.build(), overloads);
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
            CodeHighlighter.highlight(CodeTree.parse(Context.toString(value).trim()), this::colorOf, out);
        }
        else if ((value instanceof Wrapper wrapper ? wrapper.unwrap() : value) instanceof CharSequence string) {
            // As it is, so that lines stay lines.
            CodeColors.write(out, "\"" + string + "\"", CodeColors.STRING);
        }
        else {
            new ContentsWriter(this, out, false).write(value, 0);
        }
        return out.build();
    }

    /**
     * Shows on one line what an expression would result in.
     *
     * @return null if that is undefined, or if finding out could change something
     */
    public @Nullable TextLayout preview(AstNode expression) {
        boolean isLiteral = expression instanceof StringLiteral || expression instanceof NumberLiteral ||
            expression instanceof KeywordLiteral;
        Object value = isLiteral ? Scriptable.NOT_FOUND : this.evaluator.evaluate(expression);
        if (value == Scriptable.NOT_FOUND || Undefined.isUndefined(value)) {
            return null;
        }
        var out = newLayout();
        if ((value instanceof Wrapper wrapper ? wrapper.unwrap() : value) instanceof CharSequence string) {
            CodeColors.write(out, ContentsWriter.quote(string, MAX_PREVIEW_LENGTH), CodeColors.STRING);
        }
        else {
            new ContentsWriter(this, out, true).write(value, 0);
        }
        return out.build().replace('\n', ' ');
    }
}
