package dev.adventurecraft.awakening.dom;

import dev.adventurecraft.awakening.util.ObjectUtil;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

public interface NumberNode extends Node {

    Number asNumber();

    default long asLong() {
        return this.asNumber().longValue();
    }

    default double asDouble() {
        return this.asNumber().doubleValue();
    }

    boolean isInteger();

    boolean isNegative();

    boolean isZero();

    /** Whether numbers show their type, such as {@code i32(1)} instead of {@code 1}. */
    BoolProperty PREFIX = StyleProperty.ofBoolean("number-prefix", false);

    /** The style {@link #toString()} writes numbers in. */
    Style DEBUG_STYLE = StyleRule.of(PREFIX, true).resolve();

    /** The name of the number's type, as {@link #PREFIX} shows it. */
    default String typeName() {
        return "number";
    }

    /** Appends the numeric value alone, such as {@code 1}. */
    default void appendValue(StringBuilder builder) {
        builder.append(this.asNumber());
    }

    /** Appends the value as text in the given style, the way {@link #display} writes it. */
    default void appendTo(StringBuilder builder, Style style) {
        if (style.get(PREFIX)) {
            builder.append(this.typeName()).append('(');
            this.appendValue(builder);
            builder.append(')');
        }
        else {
            this.appendValue(builder);
        }
    }

    default @Override Walk display(Formatter f) {
        this.appendTo(f.beginRun(), f.style());
        return f.endRun();
    }

    /** The number in {@link #DEBUG_STYLE}, for {@link #toString()}. */
    static String toDebugString(NumberNode number) {
        var builder = new StringBuilder();
        number.appendTo(builder, DEBUG_STYLE);
        return builder.toString();
    }

    static I8 of(byte value) {
        return I8.cached(value);
    }

    static I16 of(short value) {
        if (value == 0) {
            return I16.ZERO;
        }
        return new I16(value);
    }

    static I32 of(int value) {
        if (value == 0) {
            return I32.ZERO;
        }
        return new I32(value);
    }

    static I64 of(long value) {
        if (value == 0) {
            return I64.ZERO;
        }
        return new I64(value);
    }

    static F32 of(float value) {
        if (Float.floatToRawIntBits(value) == 0) {
            return F32.ZERO;
        }
        return new F32(value);
    }

    static F64 of(double value) {
        if (Double.doubleToRawLongBits(value) == 0) {
            return F64.ZERO;
        }
        return new F64(value);
    }

    static Box of(Number value) {
        return new Box(value);
    }

    static NumberNode ofUnbox(Number value) {
        return switch (value) {
            case Byte i8 -> of(i8);
            case Short i16 -> of(i16);
            case Integer i32 -> of(i32);
            case Long i64 -> of(i64);
            case Float f32 -> of(f32);
            case Double f64 -> of(f64);
            default -> of(value);
        };
    }

    interface IntNumber extends NumberNode {
        default @Override boolean isInteger() {
            return true;
        }

        default @Override boolean isNegative() {
            return this.asLong() < 0;
        }

        default @Override boolean isZero() {
            return this.asLong() == 0;
        }
    }

    interface FloatNumber extends NumberNode {
        default @Override boolean isInteger() {
            double val = this.asDouble();
            return Double.isFinite(val) && val % 1.0 == 0.0;
        }

        default @Override boolean isNegative() {
            return Double.doubleToRawLongBits(this.asDouble()) < 0;
        }

        default @Override boolean isZero() {
            return this.asDouble() == 0.;
        }
    }

    record I8(byte value) implements IntNumber {

        private static final I8[] CACHE = ObjectUtil.make(() -> {
            var cache = new I8[256];
            for (int i = 0; i < cache.length; i++) {
                cache[i] = new I8((byte) i);
            }
            return cache;
        });

        private static final String[] STRING_CACHE = Arrays
            .stream(CACHE)
            .map(NumberNode::toDebugString)
            .toArray(String[]::new);

        public static final I8 ZERO = cached((byte) 0);

        public @Override Number asNumber() {
            return this.value;
        }

        public @Override String typeName() {
            return "i8";
        }

        public @Override void appendValue(StringBuilder builder) {
            builder.append(this.value);
        }

        public @Override @NotNull String toString() {
            return STRING_CACHE[this.value & 0xff];
        }

        public static I8 cached(byte value) {
            return CACHE[value & 0xff];
        }
    }

    record I16(short value) implements IntNumber {

        public static final I16 ZERO = new I16((short) 0);

        private static final String STRING_ZERO = NumberNode.toDebugString(ZERO);

        public @Override Number asNumber() {
            return this.value;
        }

        public @Override String typeName() {
            return "i16";
        }

        public @Override void appendValue(StringBuilder builder) {
            builder.append(this.value);
        }

        public @Override @NotNull String toString() {
            return this.value == 0 ? STRING_ZERO : NumberNode.toDebugString(this);
        }
    }

    record I32(int value) implements IntNumber {

        public static final I32 ZERO = new I32(0);

        private static final String STRING_ZERO = NumberNode.toDebugString(ZERO);

        public @Override Number asNumber() {
            return this.value;
        }

        public @Override String typeName() {
            return "i32";
        }

        public @Override void appendValue(StringBuilder builder) {
            builder.append(this.value);
        }

        public @Override @NotNull String toString() {
            return this.value == 0 ? STRING_ZERO : NumberNode.toDebugString(this);
        }
    }

    record I64(long value) implements IntNumber {

        public static final I64 ZERO = new I64(0);

        private static final String STRING_ZERO = NumberNode.toDebugString(ZERO);

        public @Override Number asNumber() {
            return this.value;
        }

        public @Override String typeName() {
            return "i64";
        }

        public @Override void appendValue(StringBuilder builder) {
            builder.append(this.value);
        }

        public @Override @NotNull String toString() {
            return this.value == 0 ? STRING_ZERO : NumberNode.toDebugString(this);
        }
    }

    record F32(float value) implements FloatNumber {

        public static final F32 ZERO = new F32(0f);

        private static final String STRING_ZERO = NumberNode.toDebugString(ZERO);

        public @Override Number asNumber() {
            return this.value;
        }

        public @Override String typeName() {
            return "f32";
        }

        public @Override void appendValue(StringBuilder builder) {
            builder.append(this.value);
        }

        public @Override double asDouble() {
            return this.value;
        }

        public @Override @NotNull String toString() {
            return this.value == 0f ? STRING_ZERO : NumberNode.toDebugString(this);
        }
    }

    record F64(double value) implements FloatNumber {

        public static final F64 ZERO = new F64(0.);

        private static final String STRING_ZERO = NumberNode.toDebugString(ZERO);

        public @Override Number asNumber() {
            return this.value;
        }

        public @Override String typeName() {
            return "f64";
        }

        public @Override void appendValue(StringBuilder builder) {
            builder.append(this.value);
        }

        public @Override double asDouble() {
            return this.value;
        }

        public @Override @NotNull String toString() {
            return this.value == 0. ? STRING_ZERO : NumberNode.toDebugString(this);
        }
    }

    record Box(Number value) implements FloatNumber {

        public @Override Number asNumber() {
            return this.value;
        }

        public @Override @NotNull String toString() {
            return NumberNode.toDebugString(this);
        }
    }
}
