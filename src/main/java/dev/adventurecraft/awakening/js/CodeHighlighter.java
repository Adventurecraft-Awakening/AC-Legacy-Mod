package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Style;
import org.mozilla.javascript.RhinoInternals;
import org.mozilla.javascript.ast.*;

import java.util.ArrayDeque;
import java.util.function.Predicate;

/**
 * Colors a script while walking its tree, whose nodes come in the order of the text. The text between them, such as
 * keywords and comments, is written on the way to the next one.
 */
public final class CodeHighlighter implements NodeVisitor {

    private final CodeTree tree;
    private final String source;
    private final Predicate<String> isFromGame;
    private final Formatter out;
    /** The comments that aren't written yet. */
    private final ArrayDeque<Comment> comments;
    /** Where the text ends that is written. */
    private int written;

    private CodeHighlighter(CodeTree tree, Predicate<String> isFromGame, Formatter out) {
        this.tree = tree;
        this.source = tree.source();
        this.isFromGame = isFromGame;
        this.out = out;
        this.comments = new ArrayDeque<>(tree.comments());
    }

    /** @param isFromGame whether a name is one that the game gives to scripts */
    public static void highlight(CodeTree tree, Predicate<String> isFromGame, Formatter out) {
        var highlighter = new CodeHighlighter(tree, isFromGame, out);
        tree.root().visit(highlighter);
        highlighter.writeBetween(tree.openText());
        highlighter.write(tree.source().length(), CodeColors.STRING);
    }

    public @Override boolean visit(AstNode node) {
        int start = Math.min(node.getAbsolutePosition(), this.source.length());
        int end = this.tree.endOf(node);
        int color = switch (node) {
            case Name name -> this.colorOf(name, end);
            case StringLiteral _ -> CodeColors.STRING;
            case NumberLiteral _, BigIntLiteral _ -> CodeColors.NUMBER;
            case RegExpLiteral _ -> CodeColors.REGEXP;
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

    private int colorOf(Name name, int end) {
        int next = end;
        while (next < this.source.length() && Character.isWhitespace(this.source.charAt(next))) {
            next++;
        }
        if (this.source.startsWith("(", next)) {
            return CodeColors.FUNCTION;
        }
        boolean isMember = name.getParent() instanceof PropertyGet get && get.getProperty() == name;
        return !isMember && this.isFromGame.test(name.getIdentifier()) ? CodeColors.GAME : 0;
    }

    /** Writes text that has no nodes: comments, keywords and punctuation. */
    private void writeBetween(int to) {
        while (!this.comments.isEmpty() && this.comments.peek().getAbsolutePosition() < to) {
            Comment comment = this.comments.poll();
            this.writeWords(comment.getAbsolutePosition());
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
        this.out.beginRun().append(this.source, this.written, to);
        if (color == 0) {
            this.out.endRun();
        }
        else {
            this.out.push(Style.COLOR, color);
            this.out.endRun();
            this.out.pop(1);
        }
        this.written = to;
    }
}
