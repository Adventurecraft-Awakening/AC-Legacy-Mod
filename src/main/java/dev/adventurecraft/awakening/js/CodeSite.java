package dev.adventurecraft.awakening.js;

import com.mojang.brigadier.context.StringRange;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.CompilerEnvirons;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.EvaluatorException;
import org.mozilla.javascript.Parser;
import org.mozilla.javascript.RhinoInternals;
import org.mozilla.javascript.ast.*;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What can be typed at a cursor in a script, as far as the text alone tells. The script may be incomplete or
 * wrong. Any thread may use it.
 *
 * @param range what a suggestion replaces
 * @param prefix the part of the range before the cursor
 * @param receiver for a {@link Kind#MEMBER}, what is before the dot; null if there is nothing
 * @param words the other names in the script, such as those of its parameters and variables
 * @param call the call whose arguments the cursor is in
 */
public record CodeSite(
    Kind kind,
    StringRange range,
    String prefix,
    @Nullable AstNode receiver,
    Set<String> words,
    @Nullable Call call
) {
    /** The keywords that a new name follows. */
    private static final Set<String> DECLARATIONS = Set.of("var", "let", "const", "function");

    public enum Kind {
        /** Nothing to suggest, such as in a string. */
        NONE,
        NAME,
        MEMBER
    }

    /**
     * @param argument the index of the argument that the cursor is in
     * @param count how many arguments there are, or 0 if none has been typed
     */
    public record Call(AstNode callee, int argument, int count) {

        /** Where the function starts in the text. */
        public int start() {
            return CodeTree.startOf(this.callee);
        }

        /** The name of the function, without what it is a member of. Empty if it has none. */
        public String name() {
            return switch (this.callee) {
                case NewExpression creation -> "new " + new Call(creation.getTarget(), 0, 0).name();
                case PropertyGet get -> get.getProperty().getIdentifier();
                case Name name -> name.getIdentifier();
                default -> "";
            };
        }
    }

    public static CodeSite locate(CodeTree tree, int cursor) {
        String source = tree.source();
        var nodes = new ArrayList<AstNode>(); // Inner ones after outer ones, and then the comments.
        tree.root().visitAll(nodes::add);

        // The word at the cursor, unless it is in something else, such as a string.
        int start = cursor;
        int end = cursor;
        int text = findText(tree, nodes, cursor);
        if (text >= 0) {
            start = text;
        }
        else {
            start = findWordStart(source, cursor);
            // A number after the cursor is no word.
            boolean isWord = start < end || end < source.length() && Character.isJavaIdentifierStart(source.charAt(end));
            while (isWord && end < source.length() && Character.isJavaIdentifierPart(source.charAt(end))) {
                end++;
            }
        }

        int before = findEndBefore(tree, start);
        Call call = findCall(source, nodes, cursor, before);
        // The tree has no node for a number in code that the parser skipped.
        boolean isNumber = start < cursor && Character.isDigit(source.charAt(start));
        if (text >= 0 || isNumber) {
            return new CodeSite(Kind.NONE, StringRange.at(cursor), "", null, Set.of(), call);
        }

        var range = new StringRange(start, end);
        String prefix = source.substring(start, cursor);
        if (isCharAt(source, before - 1, '.') && !source.startsWith("...", before - 3)) {
            return new CodeSite(Kind.MEMBER, range, prefix, findReceiver(source, nodes, before - 1), Set.of(), call);
        }
        boolean isAfterValue = isCharAt(source, before - 1, ')')
            ? nodes.stream().noneMatch(node -> isHead(node, before - 1))
            : nodes.stream().anyMatch(node -> tree.endOf(node) == before && isValue(source, node, before));
        boolean isNewName = DECLARATIONS.contains(source.substring(findWordStart(source, before), before));
        if (isAfterValue || isNewName) {
            return new CodeSite(Kind.NONE, range, prefix, null, Set.of(), call);
        }
        return new CodeSite(Kind.NAME, range, prefix, null, findWords(nodes, start), call);
    }

    /**
     * Finds the comment or literal that the cursor is in, so that what is typed there belongs to it.
     *
     * @return where it starts, or -1 if there is none
     */
    private static int findText(CodeTree tree, List<AstNode> nodes, int cursor) {
        if (tree.openText() < cursor) {
            return tree.openText();
        }
        for (AstNode node : nodes) {
            int start = CodeTree.startOf(node);
            int end = tree.endOf(node);
            boolean isIn = switch (node) {
                case StringLiteral _ -> start < cursor && cursor < end;
                case NumberLiteral _, BigIntLiteral _, RegExpLiteral _ -> start < cursor && cursor <= end;
                case TemplateCharacters _ -> start <= cursor && cursor <= end;
                case Comment _ -> start < cursor && (cursor < end || cursor == end && isOpen(tree.source(), start, end));
                default -> false;
            };
            if (isIn) {
                return start;
            }
        }
        return -1;
    }

    /** Whether a comment goes on with what is typed at its end. */
    private static boolean isOpen(String source, int start, int end) {
        return !source.startsWith("/*", start) || end - start < 4 || !source.startsWith("*/", end - 2);
    }

    /** Finds where the code before an offset ends, without spaces and comments. */
    private static int findEndBefore(CodeTree tree, int offset) {
        int end = skipSpacesBefore(tree.source(), offset);
        for (Comment comment : tree.comments().reversed()) {
            if (tree.endOf(comment) == end) {
                end = skipSpacesBefore(tree.source(), CodeTree.startOf(comment));
            }
        }
        return end;
    }

    private static int skipSpacesBefore(String source, int end) {
        while (end > 0 && Character.isWhitespace(source.charAt(end - 1))) {
            end--;
        }
        return end;
    }

    /** Whether a node has a head that ends with the parenthesis, so that a statement follows, as in "if (a) b". */
    private static boolean isHead(AstNode node, int parenthesis) {
        int offset = switch (node) {
            case IfStatement branch -> branch.getRp();
            case Loop loop -> loop.getRp();
            case WithStatement with -> with.getRp();
            default -> -1;
        };
        return offset >= 0 && CodeTree.startOf(node) + offset == parenthesis;
    }

    /**
     * Whether a node is a whole value, so that an operator follows and not another value. Values that end with an
     * inner one, such as "a + b", don't count.
     */
    private static boolean isValue(String source, AstNode node, int end) {
        return switch (node) {
            case Name _, KeywordLiteral _, StringLiteral _, NumberLiteral _, BigIntLiteral _, RegExpLiteral _,
                 TemplateLiteral _ -> true;
            // These may not be closed.
            case ArrayLiteral _, ElementGet _ -> isCharAt(source, end - 1, ']');
            case ObjectLiteral _ -> isCharAt(source, end - 1, '}');
            case UpdateExpression update -> update.isPostfix();
            case FunctionNode function ->
                function.getFunctionType() != FunctionNode.FUNCTION_STATEMENT && isCharAt(source, end - 1, '}');
            default -> false;
        };
    }

    private static int findWordStart(String source, int end) {
        while (end > 0 && Character.isJavaIdentifierPart(source.charAt(end - 1))) {
            end--;
        }
        return end;
    }

    /** @param except where the name starts that is being typed */
    private static Set<String> findWords(List<AstNode> nodes, int except) {
        var words = new LinkedHashSet<String>();
        for (AstNode node : nodes) {
            boolean isMember = node.getParent() instanceof PropertyGet get && get.getProperty() == node;
            // Rhino takes "var" for a name while nothing follows it.
            boolean isWord = node instanceof Name name && !RhinoInternals.isKeyword(name.getIdentifier());
            if (isWord && !isMember && !CodeHighlighter.isKey(node) && CodeTree.startOf(node) != except) {
                words.add(((Name) node).getIdentifier());
            }
        }
        return words;
    }

    private static @Nullable AstNode findReceiver(String source, List<AstNode> nodes, int dot) {
        int operator = isCharAt(source, dot - 1, '?') ? dot - 1 : dot;
        for (AstNode node : nodes) {
            if (node instanceof PropertyGet get && CodeTree.startOf(get) + get.getOperatorPosition() == operator) {
                return get.getTarget();
            }
        }
        return null;
    }

    /**
     * Finds the innermost call whose arguments the cursor is in.
     *
     * @param before where the code before the cursor ends
     */
    private static @Nullable Call findCall(String source, List<AstNode> nodes, int cursor, int before) {
        FunctionCall call = null;
        for (AstNode node : nodes) {
            if (node instanceof FunctionCall c && c.getLp() >= 0) {
                int start = CodeTree.startOf(c);
                int end = start + c.getRp();
                // If the call isn't closed, this is where the parser gave up.
                boolean isEnded = isCharAt(source, end, ')') || isCharAt(source, end, ';');
                if (start + c.getLp() < cursor && (!isEnded || cursor <= end)) {
                    call = c;
                }
            }
        }
        if (call == null) {
            return null;
        }
        // The last argument only ends where the tree says if the call is closed, and a comma after it starts another.
        List<AstNode> arguments = call.getArguments();
        boolean canStartAnother = isCharAt(source, before - 1, ',') &&
            isCharAt(source, CodeTree.startOf(call) + call.getRp(), ')');
        int index = 0;
        while (index < arguments.size() - (canStartAnother ? 0 : 1)) {
            AstNode argument = arguments.get(index);
            if (before <= CodeTree.startOf(argument) + argument.getLength()) {
                break;
            }
            index++;
        }
        // Rhino has an error in place of the first argument if the call isn't closed.
        boolean isAtStart = before - 1 == CodeTree.startOf(call) + call.getLp();
        boolean isEmpty = arguments.isEmpty() ||
            isAtStart && arguments.size() == 1 && arguments.getFirst() instanceof ErrorNode;
        int count = isEmpty ? 0 : Math.max(index + 1, arguments.size());
        return new Call(call instanceof NewExpression ? call : call.getTarget(), index, count);
    }

    private static boolean isCharAt(String source, int index, char ch) {
        return index >= 0 && index < source.length() && source.charAt(index) == ch;
    }

    /**
     * Makes a script that looks like an object give that object, as in the consoles of browsers. By itself,
     * <code>{a: 1}</code> is a block with a label.
     */
    public static String preferObject(String script) {
        if (!script.stripLeading().startsWith("{")) {
            return script;
        }
        String object = "(" + script + "\n)"; // The script may end with a comment.
        return parseExpression(object) instanceof ParenthesizedExpression ? object : script;
    }

    /** Parses a script that is one expression. Returns null for any other, and for one that isn't finished. */
    public static @Nullable AstNode parseExpression(String script) {
        var env = new CompilerEnvirons();
        env.setLanguageVersion(Context.VERSION_ECMASCRIPT);
        env.setXmlAvailable(false);
        try {
            var root = new Parser(env).parse(script, "<suggest>", 1);
            boolean isOnly = root.getFirstChild() != null && root.getFirstChild().getNext() == null;
            return isOnly && root.getFirstChild() instanceof ExpressionStatement statement
                ? statement.getExpression()
                : null;
        }
        catch (EvaluatorException | IllegalArgumentException | IllegalStateException | NullPointerException ex) {
            return null; // The line is being typed, so it may well be wrong. Rhino itself fails on some, as in CodeTree.
        }
    }
}
