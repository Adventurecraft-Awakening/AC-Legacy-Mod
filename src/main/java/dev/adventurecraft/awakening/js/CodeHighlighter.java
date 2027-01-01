package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Style;
import org.mozilla.javascript.RhinoInternals;
import org.mozilla.javascript.ast.*;

import java.util.ArrayDeque;
import java.util.function.ToIntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Colors a script while walking its tree, whose nodes come in the order of the text. The text between them, such as
 * keywords and comments, is written on the way to the next one.
 */
public final class CodeHighlighter implements NodeVisitor {

    /** The pieces of a regular expression that aren't plain text. Rhino's own parser doesn't tell where they are. */
    static final Pattern JS_REGEXP_PIECE = Pattern.compile("""
        (?<set> \\[ (?: \\\\. | [^\\]\\\\] )*+ ]? | \\. )
        | (?<escape> \\\\ (?: u\\{\\w*} | u\\w{4} | x\\w{2} | c\\w | [pP]\\{[^}]*} | k<[\\w$]*> | \\d+ | . ) )
        | (?<repeat> (?: [*+?] | \\{\\d+(?:,\\d*)?} ) \\?? )
        | (?<group> \\( (?: \\?(?: [:=!] | <[=!] | <[\\w$]*> ) )? | [)|^$] )
        """, Pattern.COMMENTS);

    /** The same for those of Java. Unlike in JavaScript, sets can contain others, and "\Q.*\E" is plain text. */
    public static final Pattern JAVA_REGEXP_PIECE = Pattern.compile("""
        (?<set> %s | \\. )
        | (?<escape> \\\\ (?: Q.*?(?:\\\\E|\\z) | u\\w{4} | x\\w{2} | c. | [pP]\\w | [xpPNb]\\{[^}]*} | k<\\w*> | \\d+ | . ) )
        | (?<repeat> (?: [*+?] | \\{\\d+(?:,\\d*)?} ) [?+]? )
        | (?<group> \\( (?: \\?(?: [=!>] | <[=!] | <\\w*> | [a-zA-Z]*(?:-[a-zA-Z]*)?[:)] ) )? | [)|^$] )
        """.formatted(javaSet(4)), Pattern.COMMENTS);

    private final CodeTree tree;
    private final String source;
    private final ToIntFunction<Name> nameColors;
    private final Formatter out;
    /** The comments that aren't written yet. */
    private final ArrayDeque<Comment> comments;
    /** Where the text ends that is written. */
    private int written;

    /** @param depth how many sets can be inside of each other in this one */
    private static String javaSet(int depth) {
        String inner = depth == 0 ? "\\[" : javaSet(depth - 1);
        return "\\[ \\^? ]? (?: \\\\Q.*?(?:\\\\E|\\z) | \\\\. | [^\\[\\]\\\\] | %s )*+ ]?".formatted(inner);
    }

    private CodeHighlighter(CodeTree tree, ToIntFunction<Name> nameColors, Formatter out) {
        this.tree = tree;
        this.source = tree.source();
        this.nameColors = nameColors;
        this.out = out;
        this.comments = new ArrayDeque<>(tree.comments());
    }

    /**
     * @param nameColors the color for what a name stands for, which can be a member, or 0 if that isn't known
     */
    public static void highlight(CodeTree tree, ToIntFunction<Name> nameColors, Formatter out) {
        var highlighter = new CodeHighlighter(tree, nameColors, out);
        tree.root().visit(highlighter);
        highlighter.writeBetween(tree.openText());
        if (tree.source().startsWith("/", tree.openText())) {
            highlighter.writeRegExp(tree.source().length());
        }
        else {
            highlighter.write(tree.source().length(), CodeColors.STRING);
        }
    }

    /**
     * Colors a part of the text that is a regular expression, with or without the slashes around it.
     *
     * @param pieces the pattern for its language, such as {@link #JAVA_REGEXP_PIECE}
     */
    public static void highlightRegExp(String text, int start, int end, Pattern pieces, Formatter out) {
        Matcher matcher = pieces.matcher(text).region(start, end);
        int written = start;
        while (matcher.find()) {
            write(out, text, written, matcher.start(), CodeColors.REGEXP);
            write(out, text, matcher.start(), matcher.end(), matcher.start("set") >= 0 ? CodeColors.REGEXP_SET
                : matcher.start("escape") >= 0 ? CodeColors.REGEXP_ESCAPE
                : matcher.start("repeat") >= 0 ? CodeColors.NUMBER
                : CodeColors.KEYWORD);
            written = matcher.end();
        }
        write(out, text, written, end, CodeColors.REGEXP);
    }

    public @Override boolean visit(AstNode node) {
        int start = Math.min(CodeTree.startOf(node), this.source.length());
        int end = this.tree.endOf(node);
        int color = switch (node) {
            case Name _, StringLiteral _, NumberLiteral _ when isKey(node) ->
                ((ObjectProperty) node.getParent()).isMethod() ? CodeColors.FUNCTION : CodeColors.PROPERTY;
            case Name name -> this.colorOf(name, end);
            case StringLiteral _ -> CodeColors.STRING;
            case NumberLiteral _, BigIntLiteral _ -> CodeColors.NUMBER;
            case RegExpLiteral _ -> {
                this.writeBetween(start);
                this.writeRegExp(end);
                yield 0;
            }
            case TemplateCharacters _ -> {
                start--; // The backtick or brace before them, and the backtick or "${" after them.
                end += this.source.startsWith("${", end) ? 2 : 1;
                yield CodeColors.STRING;
            }
            default -> 0;
        };
        if (color != 0 || node instanceof Name) {
            this.writeBetween(start);
            this.write(end, color);
        }
        return true;
    }

    /** Whether a node is only the key of a property. That of "{a}" is also the variable that it reads. */
    static boolean isKey(AstNode node) {
        return node.getParent() instanceof ObjectProperty property && property.getKey() == node &&
            CodeTree.startOf(property.getValue()) != CodeTree.startOf(node);
    }

    private int colorOf(Name name, int end) {
        int color = this.nameColors.applyAsInt(name);
        if (color != 0) {
            return color;
        }
        int next = end;
        while (next < this.source.length() && Character.isWhitespace(this.source.charAt(next))) {
            next++;
        }
        return this.source.startsWith("(", next) ? CodeColors.FUNCTION : 0;
    }

    private void writeRegExp(int to) {
        if (to > this.written) {
            highlightRegExp(this.source, this.written, to, JS_REGEXP_PIECE, this.out);
            this.written = to;
        }
    }

    /** Writes text that has no nodes: comments, keywords and punctuation. */
    private void writeBetween(int to) {
        while (!this.comments.isEmpty() && CodeTree.startOf(this.comments.peek()) < to) {
            Comment comment = this.comments.poll();
            this.writeWords(CodeTree.startOf(comment));
            this.write(this.tree.endOf(comment), CodeColors.COMMENT);
        }
        this.writeWords(to);
    }

    private void writeWords(int to) {
        int start = this.written;
        for (int i = start; i <= to; i++) {
            if (i < to && Character.isJavaIdentifierPart(this.source.charAt(i))) {
                continue;
            }
            if (start < i && RhinoInternals.isKeyword(this.source.substring(start, i))) {
                this.write(start, 0);
                this.write(i, CodeColors.KEYWORD);
            }
            start = i + 1;
        }
        this.write(to, 0);
    }

    /** @param color 0 for that of the text around the code */
    private void write(int to, int color) {
        if (to <= this.written) {
            return; // Some nodes overlap, such as the two of "{a}".
        }
        write(this.out, this.source, this.written, to, color);
        this.written = to;
    }

    private static void write(Formatter out, String text, int start, int end, int color) {
        if (start == end) {
            return;
        }
        out.beginRun().append(text, start, end);
        if (color == 0) {
            out.endRun();
        }
        else {
            out.push(Style.COLOR, color);
            out.endRun();
            out.pop(1);
        }
    }
}
