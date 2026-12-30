package dev.adventurecraft.awakening.nbt;

import dev.adventurecraft.awakening.text.SnbtEscape;
import dev.adventurecraft.awakening.text.TextBuffer;

import java.util.regex.Pattern;

public final class SnbtGrammar {

    public static final Pattern SIMPLE_VALUE = Pattern.compile("[A-Za-z0-9._+-]+");
    public static final String DEFAULT_INDENT = "  ";

    public static final char ITEM_SPACE = ' ';
    public static final char NEWLINE = '\n';
    public static final char QUOTE = '"';

    public static final char KEY_VALUE_SEPARATOR = ':';
    public static final char ITEM_SEPARATOR = ',';
    public static final char LIST_OPEN = '[';
    public static final char LIST_CLOSE = ']';
    public static final char LIST_TYPE_SEPARATOR = ';';
    public static final char STRUCT_OPEN = '{';
    public static final char STRUCT_CLOSE = '}';

    /** The prefix of a byte array. Unlike the suffix of a byte, vanilla reads it only in uppercase. */
    public static final char TYPE_BYTE_ARRAY = 'B';
    public static final char TYPE_BYTE = 'b';
    public static final char TYPE_SHORT = 's';
    public static final char TYPE_INT = 'I';
    public static final char TYPE_LONG = 'L';
    public static final char TYPE_FLOAT = 'f';
    public static final char TYPE_DOUBLE = 'd';

    public static void escapeString(CharSequence value, StringBuilder output) {
        SnbtEscape.escape(value, TextBuffer.of(output));
    }
}
