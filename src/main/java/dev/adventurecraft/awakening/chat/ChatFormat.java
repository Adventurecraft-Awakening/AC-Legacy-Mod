package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.ArrayListNode;
import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleRule;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

public enum ChatFormat {
    BLACK('0', 0),
    DARK_BLUE('1', 0xaa0000),
    DARK_GREEN('2', 0x00aa00),
    DARK_AQUA('3', 0xaaaa00),
    DARK_RED('4', 0x0000aa),
    DARK_PURPLE('5', 0xaa00aa),
    GOLD('6', 0x00aaff),
    GRAY('7', 0xaaaaaa),
    DARK_GRAY('8', 0x555555),
    BLUE('9', 0xff5555),
    GREEN('a', 0x55ff55),
    AQUA('b', 0xffff55),
    RED('c', 0x5555ff),
    LIGHT_PURPLE('d', 0xff55ff),
    YELLOW('e', 0x55ffff),
    WHITE('f', 0xffffff),

    OBFUSCATED('k'),
    BOLD('l'),
    STRIKETHROUGH('m'),
    UNDERLINE('n'),
    ITALIC('o'),
    RESET('r', null);

    /** Starts a code in text; the next char says which format. */
    public static final char CODE_PREFIX = '§';

    private static final ChatFormat[] CODE_LOOKUP = {
        BLACK, DARK_BLUE, DARK_GREEN, DARK_AQUA, DARK_RED, DARK_PURPLE, GOLD, GRAY, // [0..=7]
        DARK_GRAY, BLUE, GREEN, AQUA, RED, LIGHT_PURPLE, YELLOW, WHITE,             // [8..=f]
        null, null, null, null, OBFUSCATED, BOLD, STRIKETHROUGH, UNDERLINE,         // [g,h,i,j, k,l,m,n]
        ITALIC, null, null, RESET, null, null, null, null,                          // [o,p,q,r, s,t,u,v]
    };

    private final char code;
    private final boolean isFormat;
    private final @Nullable Integer color;
    private final String toString;

    ChatFormat(char code, boolean isFormat, @Nullable Integer color) {
        this.code = code;
        this.isFormat = isFormat;
        this.color = color;
        this.toString = "" + CODE_PREFIX + code;
    }

    ChatFormat(char code, @Nullable Integer color) {
        this(code, false, color);
    }

    ChatFormat(char code) {
        this(code, true, null);
    }

    public char code() {
        return this.code;
    }

    public boolean isFormat() {
        return this.isFormat;
    }

    public boolean isColor() {
        return !this.isFormat && this.code() != RESET.code();
    }

    public @Nullable Integer color() {
        return this.color;
    }

    public String getName() {
        return this.name().toLowerCase(Locale.ROOT);
    }

    public @Override String toString() {
        return this.toString;
    }

    public StyleRule apply(StyleRule style) {
        return switch (this) {
            case OBFUSCATED -> style.with(Style.OBFUSCATED, true);
            case BOLD -> style.with(Style.BOLD, true);
            case STRIKETHROUGH -> style.with(Style.STRIKETHROUGH, true);
            case UNDERLINE -> style.with(Style.UNDERLINED, true);
            case ITALIC -> style.with(Style.ITALIC, true);
            case RESET -> StyleRule.EMPTY;
            default -> style.with(Style.COLOR, this.color());
        };
    }

    public StyleRule toStyle() {
        return this.apply(StyleRule.EMPTY);
    }

    /**
     * Pushes the values {@link #apply} sets, during a walk.
     *
     * @return the count to pop.
     * @throws IllegalArgumentException for {@link #RESET}, which the caller undoes by popping.
     */
    public int push(Formatter f) {
        switch (this) {
            case OBFUSCATED -> f.push(Style.OBFUSCATED, true);
            case BOLD -> f.push(Style.BOLD, true);
            case STRIKETHROUGH -> f.push(Style.STRIKETHROUGH, true);
            case UNDERLINE -> f.push(Style.UNDERLINED, true);
            case ITALIC -> f.push(Style.ITALIC, true);
            case RESET -> throw new IllegalArgumentException("Reset is undone by popping.");
            default -> f.push(Style.COLOR, this.color());
        }
        return 1;
    }

    /**
     * Splits text with {@code §} codes into styled text nodes, the way the old chat read it: a code
     * holds until {@code §r} or the end of the text. See {@link #getByLegacyCode}.
     */
    public static Node parseLegacy(String text) {
        int code = text.indexOf(CODE_PREFIX);
        if (code < 0) {
            return Node.text(text);
        }
        var nodes = new ArrayListNode();
        StyleRule style = StyleRule.EMPTY;
        int start = 0;
        while (code >= 0 && code + 1 < text.length()) {
            if (code > start) {
                nodes.add(Node.text(text.substring(start, code), style));
            }
            style = getByLegacyCode(text.charAt(code + 1)).apply(style);
            start = code + 2;
            code = text.indexOf(CODE_PREFIX, start);
        }
        if (start < text.length()) {
            // Keeps a lone § at the end; the layout drops it.
            nodes.add(Node.text(text.substring(start), style));
        }
        return nodes;
    }

    /**
     * Whether a {@code §} code starts at the index: a {@code §} with another char before the end.
     * Every reader of codes goes through this and {@link #getByLegacyCode}, so that they agree.
     */
    public static boolean isLegacyCode(CharSequence text, int index, int end) {
        return index + 1 < end && text.charAt(index) == CODE_PREFIX;
    }

    /**
     * The format of a {@code §} code in text. As in vanilla b1.7.3 and AdventureCraft, only the 16
     * colors are codes, in either case, and any other char means white. {@link #RESET} is our addition,
     * in lowercase only.
     */
    public static ChatFormat getByLegacyCode(char c) {
        if (c == RESET.code) {
            return RESET;
        }
        ChatFormat format = getByCode(c);
        return format != null && format.isColor() ? format : WHITE;
    }

    /** The format with the code, in either case, including those that text codes can't set. */
    public static @Nullable ChatFormat getByCode(char c) {
        char lower = Character.toLowerCase(c);
        if (lower >= '0' && lower <= '9') {
            return CODE_LOOKUP[lower - '0'];
        }
        int i = lower - 'a' + 10;
        if (lower < 'a' || i >= CODE_LOOKUP.length) {
            return null;
        }
        return CODE_LOOKUP[i];
    }
}
