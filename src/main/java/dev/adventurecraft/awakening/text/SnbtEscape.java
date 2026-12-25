package dev.adventurecraft.awakening.text;

import java.util.function.IntPredicate;

/**
 * Escapes the contents of a quoted SNBT string so that it stays readable: only quotes, backslashes,
 * control characters and unpaired surrogates. {@link JsonEscape} also escapes everything that is
 * unsafe in HTML or outside ASCII.
 */
public final class SnbtEscape {

    private SnbtEscape() {
    }

    public static void escape(CharSequence value, TextBuffer output) {
        escape(value, output, codePoint -> true);
    }

    /** @param readable whether a code point can stay as it is; the others are escaped as well. */
    public static void escape(CharSequence value, TextBuffer output, IntPredicate readable) {
        int length = value.length();
        int start = 0;
        int i = 0;
        while (i < length) {
            int codePoint = Character.codePointAt(value, i);
            int next = i + Character.charCount(codePoint);
            if (needsEscaping(codePoint) || !readable.test(codePoint)) {
                output.append(value, start, i);
                for (int j = i; j < next; j++) {
                    JsonEscape.DEFAULT.escapeChar(value.charAt(j), output);
                }
                start = next;
            }
            i = next;
        }
        output.append(value, start, length);
    }

    private static boolean needsEscaping(int codePoint) {
        return codePoint == '"' || codePoint == '\\' || Character.isISOControl(codePoint)
            || (codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE);
    }
}
