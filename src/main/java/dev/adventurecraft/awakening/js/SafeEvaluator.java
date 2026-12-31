package dev.adventurecraft.awakening.js;

import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.Token;
import org.mozilla.javascript.Undefined;
import org.mozilla.javascript.ast.*;

import java.util.List;

/**
 * Works out the value of an expression without running it, so that nothing can change. It only knows literals,
 * variables, and the getters that {@link ScopeInspector} reads.
 */
final class SafeEvaluator {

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
            case Name name -> known(this.inspector.readName(name.getIdentifier()));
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
            case PropertyGet get ->
                this.readMember(this.valueOf(get.getTarget()), get.getProperty().getIdentifier());
            case ElementGet get -> this.readMember(this.valueOf(get.getTarget()), this.valueOf(get.getElement()));
            default -> throw new UnknownValue();
        };
    }

    private Object[] valuesOf(List<AstNode> nodes) {
        return nodes.stream().map(this::valueOf).toArray();
    }

    private static Object known(@Nullable Object value) {
        if (value == Scriptable.NOT_FOUND) {
            throw new UnknownValue();
        }
        return value;
    }

    private static boolean isNothing(@Nullable Object value) {
        return value == null || Undefined.isUndefined(value);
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
}
