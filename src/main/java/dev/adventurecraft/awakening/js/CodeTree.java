package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.extension.js.ExAstNode;
import org.mozilla.javascript.CompilerEnvirons;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Parser;
import org.mozilla.javascript.ScriptRuntime;
import org.mozilla.javascript.Token;
import org.mozilla.javascript.ast.*;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.SortedSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Rhino's syntax tree of a script that may not be finished, with its comments. Where something is missing, it has an
 * {@link ErrorNode}. Nothing changes it, so any thread may use it.
 *
 * @param openText where a string, template or regular expression starts that isn't closed, or the end of the script
 */
public record CodeTree(String source, AstRoot root, int openText) {

    /** The errors for text that isn't closed. */
    private static final Set<String> OPEN_TEXT_ERRORS = Stream
        .of("msg.unterminated.string.lit", "msg.unterminated.re.lit", "msg.unexpected.eof", "msg.invalid.escape")
        .map(ScriptRuntime::getMessageById)
        .collect(Collectors.toSet());

    /** Needs no {@link Context}, so any thread may call it. */
    public static CodeTree parse(String source) {
        var env = CompilerEnvirons.ideEnvirons();
        env.setLanguageVersion(Context.VERSION_ECMASCRIPT);
        env.setXmlAvailable(false);
        env.setStrictMode(false);
        env.setRecordingComments(true);
        env.setRecordingLocalJsDocComments(false);
        var errors = new ErrorCollector();
        try {
            AstRoot root = new Parser(env, errors).parse(toScannable(source), "<code>", 1);
            root.visit(node -> {
                if (node instanceof ExAstNode keeper) {
                    keeper.keepPosition(startOf(node));
                }
                return true;
            });
            return new CodeTree(source, root, findOpenText(source, errors.getErrors()));
        }
        catch (IllegalArgumentException | IllegalStateException | NullPointerException | StackOverflowError ex) {
            // Rhino itself fails on some nonsense, such as "({*" and "function {1n", and on too deeply nested code.
            return new CodeTree(source, new AstRoot(), source.length());
        }
    }

    /** The tree may have no node for it, as Rhino drops a statement that starts with such text. */
    private static int findOpenText(String source, List<ParseProblem> errors) {
        for (ParseProblem error : errors) {
            if (error.getFileOffset() < source.length() && OPEN_TEXT_ERRORS.contains(error.getMessage())) {
                return error.getFileOffset();
            }
        }
        return source.length();
    }

    /**
     * Changes a script so that Rhino gives the right positions in it. The scanner counts code points instead of chars,
     * so surrogates are replaced. At the end of the input, it moves its cursor back without having moved it forward,
     * which puts token ends one off. It never gets there with a line break at the end.
     */
    private static String toScannable(String source) {
        var builder = new StringBuilder(source);
        for (int i = 0; i < builder.length(); i++) {
            if (Character.isSurrogate(builder.charAt(i))) {
                builder.setCharAt(i, '_');
            }
        }
        return builder.append('\n').toString();
    }

    /** The comments, in the order of the text. */
    SortedSet<Comment> comments() {
        SortedSet<Comment> comments = this.root.getComments();
        return comments == null ? Collections.emptySortedSet() : comments;
    }

    /**
     * Where a node starts. Rhino only knows that relative to the parent, and {@link AstNode#getAbsolutePosition} climbs
     * to the root. This stops at the first node that keeps its position.
     */
    static int startOf(AstNode node) {
        int sum = 0;
        for (AstNode next = node; next != null; next = next.getParent()) {
            if (next instanceof ExAstNode keeper && keeper.getKeptPosition() >= 0) {
                return sum + keeper.getKeptPosition();
            }
            sum += next.getPosition();
        }
        return sum;
    }

    /** Where a node ends. */
    int endOf(AstNode node) {
        // The length of these is one too long.
        int length = node instanceof KeywordLiteral ? Token.keywordToName(node.getType()).length() : node.getLength();
        return Math.min(startOf(node) + length, this.source.length());
    }
}
