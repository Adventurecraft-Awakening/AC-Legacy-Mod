package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.dom.Formatter;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** The regular expressions of a language, to color them and to show mistakes in them. */
public enum RegExpSyntax {

    JS(
        "\\[ (?: \\\\. | [^\\]\\\\] )*+ ]?",
        "u\\{\\w*} | c\\w | [pP]\\{[^}]*} | k<[\\w$]*>",
        "\\??",
        ": | <[\\w$]*>"
    ),
    /** Unlike in JavaScript, sets can contain others, and "\Q.*\E" is plain text. */
    JAVA(
        javaSet(4),
        "Q.*?(?:\\\\E|\\z) | c. | [pP]\\w | [xpPNb]\\{[^}]*} | k<\\w*>",
        "[?+]?",
        "> | <\\w*> | [a-zA-Z]*(?:-[a-zA-Z]*)?[:)]"
    );

    /** Finds what isn't plain text. The parsers of both languages don't tell where that is. */
    private final Pattern piece;

    /**
     * Each is a pattern for what the other language doesn't have in the same way.
     *
     * @param set          in brackets
     * @param escapes      what can follow a backslash
     * @param repeatSuffix what can follow a repeat, such as "?" for as few as possible
     * @param groups       what can follow "(?"
     */
    RegExpSyntax(String set, String escapes, String repeatSuffix, String groups) {
        this.piece = Pattern.compile("""
            (?<set> %s | \\. )
            | (?<escape> \\\\ (?: %s | u\\w{4} | x\\w{2} | \\d+ | . ) )
            | (?<repeat> (?: [*+?] | \\{\\d+(?:,\\d*)?} ) %s )
            | (?<group> \\( (?: \\?(?: [=!] | <[=!] | %s ) )? | [)|^$] )
            """.formatted(set, escapes, repeatSuffix, groups), Pattern.COMMENTS);
    }

    /** @param depth how many sets can be inside of each other in this one */
    private static String javaSet(int depth) {
        String inner = depth == 0 ? "\\[" : javaSet(depth - 1);
        return "\\[ \\^? ]? (?: \\\\Q.*?(?:\\\\E|\\z) | \\\\. | [^\\[\\]\\\\] | %s )*+ ]?".formatted(inner);
    }

    /** Colors a part of the text that is a regular expression, with or without the slashes around it. */
    public void highlight(String text, int start, int end, Formatter out) {
        Matcher pieces = this.piece.matcher(text).region(start, end);
        int written = start;
        while (pieces.find()) {
            CodeColors.write(out, text.substring(written, pieces.start()), CodeColors.REGEXP);
            CodeColors.write(out, pieces.group(), pieces.start("set") >= 0 ? CodeColors.REGEXP_SET
                : pieces.start("escape") >= 0 ? CodeColors.REGEXP_ESCAPE
                : pieces.start("repeat") >= 0 ? CodeColors.NUMBER
                : CodeColors.KEYWORD);
            written = pieces.end();
        }
        CodeColors.write(out, text.substring(written, end), CodeColors.REGEXP);
    }

    /**
     * Makes a mistake about all of the pieces that it is in, as parsers may stop inside of one, such as before the "]"
     * of "[b-a]".
     */
    CodeTree.Mistake findMistake(String pattern, String message, int start, int end) {
        int first = start;
        int last = end;
        Matcher pieces = this.piece.matcher(pattern);
        while (pieces.find() && pieces.start() < last) {
            if (pieces.end() > start) {
                first = Math.min(first, pieces.start());
                last = Math.max(last, pieces.end());
            }
        }
        return new CodeTree.Mistake(message, first, last);
    }

    /** Java only tells a position in or after the piece that the mistake is in. */
    public static CodeTree.Mistake findMistake(PatternSyntaxException error) {
        String pattern = error.getPattern();
        int index = error.getIndex();
        if (error.getDescription().startsWith("Unmatched closing")) {
            index++; // The only one that is before its char.
        }
        index = findParsedChar(pattern, index);
        return JAVA.findMistake(pattern, error.getDescription(), index, index + 1);
    }

    /**
     * Finds the char that Java means by an index. It counts code points, and replaces "\Q.*\E" by "\.\*" before it reads
     * a pattern.
     *
     * @return the last char for an index after the end
     */
    private static int findParsedChar(String pattern, int index) {
        int parsed = 0;
        boolean isQuoted = false;
        boolean isQuoteStart = false;
        boolean isEscaped = false;
        for (int i = 0; i < pattern.length(); ) {
            if (!isEscaped && pattern.startsWith(isQuoted ? "\\E" : "\\Q", i)) {
                isQuoted = !isQuoted;
                isQuoteStart = isQuoted;
                i += 2;
                continue;
            }
            int c = pattern.codePointAt(i);
            if (isQuoteStart && c >= '0' && c <= '9') {
                parsed += 3; // Java writes "\x31" for a "1" there.
            }
            else if (isQuoted && c < 128 && !Character.isLetterOrDigit(c)) {
                parsed++; // The backslash in front of it.
            }
            parsed++;
            if (parsed > index) {
                return i;
            }
            isEscaped = !isQuoted && !isEscaped && c == '\\';
            isQuoteStart = false;
            i += Character.charCount(c);
        }
        return pattern.length() - 1;
    }
}
