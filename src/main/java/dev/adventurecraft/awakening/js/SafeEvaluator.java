package dev.adventurecraft.awakening.js;

import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.NativeArray;
import org.mozilla.javascript.NativeJavaObject;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.RhinoInternals;
import org.mozilla.javascript.ScriptRuntime;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.Token;
import org.mozilla.javascript.Undefined;
import org.mozilla.javascript.ast.*;

import java.math.BigInteger;
import java.util.List;
import java.util.Set;

/**
 * Works out the value of an expression without running it, so that nothing can change. It only knows operators,
 * variables, the getters that {@link ScopeInspector} reads, and calls to built-in functions that just compute something.
 * <p>
 * Operators and functions may call {@code toString} and {@code valueOf} of an object, which can be code of a script.
 * So they only get {@linkplain #isPlain plain values}. Functions also only get {@linkplain #isShort short texts}, and
 * those with a small call but a huge result, such as {@code repeat}, are left out. So are regular expressions: they can
 * take forever, and matching changes them.
 * <p>
 * Some functions look up others to call, which a script can replace: {@code split} and {@code replace} of a text, and
 * {@code slice} of an array. These are left out too.
 */
final class SafeEvaluator {

    private static final Set<String> GLOBAL_FUNCTIONS = Set.of(
        "Boolean", "Number", "String", "decodeURI", "decodeURIComponent", "encodeURI", "encodeURIComponent",
        "isFinite", "isNaN", "parseFloat", "parseInt");

    private static final Set<String> MATH_FUNCTIONS = Set.of(
        "abs", "acos", "acosh", "asin", "asinh", "atan", "atan2", "atanh", "cbrt", "ceil", "clz32", "cos", "cosh",
        "exp", "expm1", "floor", "fround", "hypot", "imul", "log", "log10", "log1p", "log2", "max", "min", "pow",
        "round", "sign", "sin", "sinh", "sqrt", "tan", "tanh", "trunc");

    private static final Set<String> NUMBER_FUNCTIONS = Set.of(
        "toExponential", "toFixed", "toPrecision", "toString", "valueOf");

    private static final Set<String> STRING_FUNCTIONS = Set.of(
        "at", "charAt", "charCodeAt", "codePointAt", "concat", "endsWith", "includes", "indexOf", "lastIndexOf",
        "slice", "startsWith", "substr", "substring", "toLowerCase", "toString", "toUpperCase", "trim", "trimEnd",
        "trimStart", "valueOf");

    private static final Set<String> ARRAY_FUNCTIONS = Set.of(
        "at", "includes", "indexOf", "join", "lastIndexOf");

    /** Functions don't get longer arrays and texts, as this runs again for each typed letter. */
    private static final int MAX_LENGTH = 1000;

    private final Context context;
    private final Scriptable scope;
    private final ScopeInspector inspector;

    SafeEvaluator(Context context, Scriptable scope, ScopeInspector inspector) {
        this.context = context;
        this.scope = scope;
        this.inspector = inspector;
    }

    /** Thrown where only running the code could tell its value. */
    private static final class UnknownValue extends RuntimeException {

        UnknownValue() {
            super(null, null, false, false);
        }
    }

    /** @return {@link Scriptable#NOT_FOUND} if the value isn't known, or if running the expression would fail */
    Object evaluate(AstNode node) {
        try {
            return this.valueOf(node);
        }
        catch (UnknownValue | RhinoException ex) {
            return Scriptable.NOT_FOUND; // Expected of code that is still being typed.
        }
    }

    private Object valueOf(AstNode node) {
        return switch (node) {
            case ParenthesizedExpression parens -> this.valueOf(parens.getExpression());
            case Name name -> {
                if (isLocal(name)) {
                    throw new UnknownValue(); // This code isn't running, so it has no value yet.
                }
                yield known(this.inspector.readName(name.getIdentifier()));
            }
            case StringLiteral string -> string.getValue();
            case NumberLiteral number -> number.getNumber();
            case KeywordLiteral keyword -> switch (keyword.getType()) {
                case Token.THIS -> this.scope;
                case Token.TRUE -> true;
                case Token.FALSE -> false;
                case Token.NULL -> null;
                case Token.UNDEFINED -> Undefined.instance;
                default -> throw new UnknownValue();
            };
            case ArrayLiteral array -> this.context.newArray(this.scope, this.valuesOf(array.getElements()));
            case ObjectLiteral object -> this.createObject(object);
            case ConditionalExpression choice -> this.valueOf(ScriptRuntime.toBoolean(
                this.valueOf(choice.getTestExpression())) ? choice.getTrueExpression() : choice.getFalseExpression());
            case UnaryExpression unary -> applyUnary(unary.getOperator(), this.valueOf(unary.getOperand()));
            case PropertyGet get ->
                this.readMember(this.valueOf(get.getTarget()), get.getProperty().getIdentifier());
            case ElementGet get -> this.readMember(this.valueOf(get.getTarget()), this.valueOf(get.getElement()));
            case InfixExpression infix -> this.applyInfix(infix);
            case NewExpression ignored -> throw new UnknownValue();
            case FunctionCall call -> this.call(call);
            default -> throw new UnknownValue();
        };
    }

    /** Whether a function or block around the name defines it. {@link Name#isLocalName} misses arrow functions. */
    private static boolean isLocal(Name name) {
        Scope scope = name.getEnclosingScope();
        while (scope != null && !(scope instanceof AstRoot)) {
            if (scope.getSymbol(name.getIdentifier()) != null) {
                return true;
            }
            scope = scope.getEnclosingScope();
        }
        return false;
    }

    private Object[] valuesOf(List<AstNode> nodes) {
        return nodes.stream().map(this::valueOf).toArray();
    }

    private Object createObject(ObjectLiteral literal) {
        int size = literal.getElements().size();
        Object[] names = new Object[size];
        Object[] values = new Object[size];
        for (int i = 0; i < size; i++) {
            if (!(literal.getElements().get(i) instanceof ObjectProperty property)) {
                throw new UnknownValue(); // Such as "...other".
            }
            names[i] = RhinoInternals.getPropertyKey(property);
            if (names[i] == null) {
                throw new UnknownValue(); // Such as "[name]: 1".
            }
            values[i] = this.valueOf(property.getValue());
            // Rhino asks for the prototypes of a new prototype, to find circles.
            if (names[i].equals("__proto__") && values[i] instanceof Scriptable prototype &&
                ScopeInspector.inheritsProxy(prototype)) {
                throw new UnknownValue();
            }
        }
        return ScriptRuntime.newObjectLiteral(names, values, this.context, this.scope);
    }

    private static Object known(@Nullable Object value) {
        if (value == Scriptable.NOT_FOUND) {
            throw new UnknownValue();
        }
        return value;
    }

    /** Whether operators and functions can use the value without running code of a script. */
    private static boolean isPlain(@Nullable Object value) {
        if (value instanceof NativeJavaObject wrapper) {
            if (ScopeInspector.hasToPrimitive(wrapper)) {
                return false; // Text from Java has the prototype of String.
            }
            value = wrapper.unwrap();
        }
        return isNothing(value) || value instanceof CharSequence || value instanceof Boolean ||
            // Powers of a BigInt can take forever.
            (value instanceof Number && !(value instanceof BigInteger));
    }

    /** Whether a function can't make a huge result of it, as {@code join} does with a long separator. */
    private static boolean isShort(@Nullable Object value) {
        Object text = value instanceof NativeJavaObject wrapper ? wrapper.unwrap() : value;
        return !(text instanceof CharSequence chars) || chars.length() <= MAX_LENGTH;
    }

    private static boolean isNothing(@Nullable Object value) {
        return value == null || Undefined.isUndefined(value);
    }

    private static void requirePlain(@Nullable Object value) {
        if (!isPlain(value)) {
            throw new UnknownValue();
        }
    }

    private Object readMember(@Nullable Object target, @Nullable Object key) {
        if (isNothing(target)) {
            throw new UnknownValue();
        }
        Scriptable object = Context.toObject(target, this.scope);
        return known(switch (key) {
            case Number number when number.doubleValue() == number.intValue() ->
                this.inspector.read(object, number.intValue());
            case CharSequence name -> this.inspector.read(object, name.toString());
            case null, default -> Scriptable.NOT_FOUND;
        });
    }

    private static Object applyUnary(int operator, @Nullable Object value) {
        if (operator == Token.NOT) {
            return !ScriptRuntime.toBoolean(value);
        }
        if (operator == Token.TYPEOF) {
            return ScriptRuntime.typeof(value);
        }
        requirePlain(value);
        return switch (operator) {
            case Token.POS -> ScriptRuntime.toNumber(value);
            case Token.NEG -> ScriptRuntime.negate(ScriptRuntime.toNumeric(value));
            case Token.BITNOT -> ScriptRuntime.bitwiseNOT(ScriptRuntime.toNumeric(value));
            default -> throw new UnknownValue();
        };
    }

    private Object applyInfix(InfixExpression infix) {
        int operator = infix.getOperator();
        Object left = this.valueOf(infix.getLeft());
        // These may not need the other side.
        switch (operator) {
            case Token.AND:
                return ScriptRuntime.toBoolean(left) ? this.valueOf(infix.getRight()) : left;
            case Token.OR:
                return ScriptRuntime.toBoolean(left) ? left : this.valueOf(infix.getRight());
            case Token.NULLISH_COALESCING:
                return isNothing(left) ? this.valueOf(infix.getRight()) : left;
        }

        Object right = this.valueOf(infix.getRight());
        switch (operator) {
            case Token.SHEQ:
                return ScriptRuntime.shallowEq(left, right);
            case Token.SHNE:
                return !ScriptRuntime.shallowEq(left, right);
            case Token.EQ, Token.NE:
                if (!isNothing(left) && !isNothing(right)) {
                    requirePlain(left);
                    requirePlain(right);
                }
                return ScriptRuntime.eq(left, right) == (operator == Token.EQ);
        }

        requirePlain(left);
        requirePlain(right);
        return switch (operator) {
            case Token.ADD -> ScriptRuntime.add(left, right, this.context);
            case Token.LT, Token.LE, Token.GT, Token.GE -> ScriptRuntime.compare(left, right, operator);
            default -> calculate(operator, ScriptRuntime.toNumeric(left), ScriptRuntime.toNumeric(right));
        };
    }

    private static Number calculate(int operator, Number left, Number right) {
        return switch (operator) {
            case Token.SUB -> ScriptRuntime.subtract(left, right);
            case Token.MUL -> ScriptRuntime.multiply(left, right);
            case Token.DIV -> ScriptRuntime.divide(left, right);
            case Token.MOD -> ScriptRuntime.remainder(left, right);
            case Token.EXP -> ScriptRuntime.exponentiate(left, right);
            case Token.BITAND -> ScriptRuntime.bitwiseAND(left, right);
            case Token.BITOR -> ScriptRuntime.bitwiseOR(left, right);
            case Token.BITXOR -> ScriptRuntime.bitwiseXOR(left, right);
            case Token.LSH -> ScriptRuntime.leftShift(left, right);
            case Token.RSH -> ScriptRuntime.signedRightShift(left, right);
            case Token.URSH -> ScriptRuntime.toUint32(left) >>> (ScriptRuntime.toInt32(right) & 31);
            default -> throw new UnknownValue(); // Such as an assignment.
        };
    }

    private Object call(FunctionCall call) {
        Object target = null;
        Object function;
        Set<String> allowed;
        if (call.getTarget() instanceof PropertyGet get) {
            target = this.valueOf(get.getTarget());
            allowed = this.findFunctions(target);
            function = this.readMember(target, get.getProperty().getIdentifier());
        }
        else {
            allowed = GLOBAL_FUNCTIONS;
            function = this.valueOf(call.getTarget());
        }
        // By its own name, as a script can put another function in its place.
        String name = RhinoInternals.getBuiltInName(function);
        // ScriptGetterTest checks that the getters of the script API only read.
        boolean isGetter = target instanceof NativeJavaObject java && call.getArguments().isEmpty() &&
            RhinoInternals.isGetter(java, function);
        if (!isGetter && (name == null || !allowed.contains(name))) {
            throw new UnknownValue();
        }

        Object[] arguments = this.valuesOf(call.getArguments());
        for (Object argument : arguments) {
            if (!isPlain(argument) || !isShort(argument)) {
                throw new UnknownValue();
            }
        }
        Scriptable self = target == null ? this.scope : Context.toObject(target, this.scope);
        // Also an array, as a script can give it a function of text.
        if ((target instanceof CharSequence || target instanceof NativeArray) && !this.convertsToText(self)) {
            throw new UnknownValue();
        }
        return ScriptRuntime.doTopCall((Function) function, this.context, this.scope, self, arguments);
    }

    /** Whether the functions of text can turn the object of a text or array into it without running code of a script. */
    private boolean convertsToText(Scriptable object) {
        return !ScopeInspector.hasToPrimitive(object) &&
            "toString".equals(RhinoInternals.getBuiltInName(this.inspector.read(object, "toString")));
    }

    /** The names of the functions that are safe to call on the value. */
    private Set<String> findFunctions(@Nullable Object target) {
        return switch (target) {
            case CharSequence ignored when isShort(target) -> STRING_FUNCTIONS;
            case Number ignored when isPlain(target) -> NUMBER_FUNCTIONS;
            case NativeArray array when this.hasPlainItems(array) -> ARRAY_FUNCTIONS;
            case Scriptable object when object.getClassName().equals("Math") -> MATH_FUNCTIONS;
            case null, default -> Set.of();
        };
    }

    private boolean hasPlainItems(NativeArray array) {
        if (array.getLength() > MAX_LENGTH) {
            return false;
        }
        for (int i = 0; i < array.getLength(); i++) {
            Object item = this.inspector.read(array, i);
            if (item == Scriptable.NOT_FOUND || !isPlain(item) || !isShort(item)) {
                return false; // A hole reads from the prototype, and a getter runs.
            }
        }
        return true;
    }
}
