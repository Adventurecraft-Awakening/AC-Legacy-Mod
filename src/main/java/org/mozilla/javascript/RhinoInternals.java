package org.mozilla.javascript;

import dev.adventurecraft.awakening.js.JsToken;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Executable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * The parts of Rhino that code suggestions and highlighting need but that it keeps package-private, which is why
 * this class is in Rhino's package. Compare it with {@link TokenStream} and {@link Parser} when updating Rhino.
 */
public final class RhinoInternals {

    private RhinoInternals() {
    }

    /**
     * Splits a script into tokens with Rhino's own scanner. Works on unfinished code, and needs no {@link Context},
     * so any thread may call it. A string, comment, template or regular expression that isn't closed ends with the
     * script.
     */
    public static List<JsToken> tokenize(String source) {
        var env = CompilerEnvirons.ideEnvirons();
        env.setLanguageVersion(Context.VERSION_ECMASCRIPT);
        env.setXmlAvailable(false);
        env.setStrictMode(false);
        var parser = new Parser(env);

        var scanner = new TokenStream(parser, null, toScannable(source), 1);
        parser.currentPos = scanner; // For reporting errors.

        var tokens = new ArrayList<JsToken>();
        var braces = new ArrayDeque<Boolean>(); // Whether each open brace belongs to a template.
        try {
            while (true) {
                int type = scanner.getToken();
                int start = scanner.tokenBeg;
                if (type == Token.EOF || start >= source.length()) {
                    return tokens;
                }
                if (type == Token.EOL || (!tokens.isEmpty() && start < tokens.getLast().end())) {
                    continue; // The scanner stops at a wrong escape and goes on inside the string.
                }

                if (type == Token.LC) {
                    braces.push(false);
                }
                boolean resumesTemplate = type == Token.RC && !braces.isEmpty() && braces.pop();

                JsToken.Kind kind;
                int end;
                if (type == Token.TEMPLATE_LITERAL || resumesTemplate) {
                    // Up to the closing backtick, or to the brace of the next expression in it.
                    type = scanner.readTemplateLiteral(false);
                    kind = JsToken.Kind.TEMPLATE;
                    if (type == Token.ERROR) {
                        tokens.add(new JsToken(kind, type, start, source.length()));
                        return tokens;
                    }
                    end = scanner.getCursor();
                    if (type == Token.TEMPLATE_LITERAL_SUBST) {
                        braces.push(true);
                    }
                }
                else if ((type == Token.DIV || type == Token.ASSIGN_DIV) && !JsToken.endsValue(tokens)) {
                    scanner.readRegExp(type);
                    type = Token.REGEXP;
                    kind = JsToken.Kind.REGEXP;
                    end = scanner.getCursor();
                }
                else if (type == Token.ERROR) {
                    char first = source.charAt(start);
                    boolean isString = first == '"' || first == '\'';
                    kind = isString ? JsToken.Kind.STRING : JsToken.Kind.ERROR;
                    end = isString ? endOfLine(source, start) : Math.max(scanner.getCursor(), start + 1);
                }
                else {
                    kind = kindOf(type, source.charAt(start));
                    // Not tokenEnd, which is one off for some tokens, such as names.
                    end = scanner.getCursor();
                }
                tokens.add(new JsToken(kind, type, start, Math.min(end, source.length())));
            }
        }
        catch (IOException ex) {
            throw new UncheckedIOException(ex); // The scanner reads from a string.
        }
    }

    private static JsToken.Kind kindOf(int type, char first) {
        return switch (type) {
            case Token.NAME -> JsToken.Kind.NAME;
            case Token.STRING -> JsToken.Kind.STRING;
            case Token.NUMBER, Token.BIGINT -> JsToken.Kind.NUMBER;
            case Token.COMMENT -> JsToken.Kind.COMMENT;
            default -> isWordPart(first) ? JsToken.Kind.KEYWORD : JsToken.Kind.PUNCTUATION;
        };
    }

    /**
     * Changes a script so that Rhino gives the right positions in it. The scanner counts code points instead of chars,
     * so surrogates are replaced. At the end of the input, it moves its cursor back without having moved it forward,
     * which puts token ends one off. It never gets there with a line break at the end.
     */
    public static String toScannable(String source) {
        var builder = new StringBuilder(source);
        for (int i = 0; i < builder.length(); i++) {
            if (Character.isSurrogate(builder.charAt(i))) {
                builder.setCharAt(i, '_');
            }
        }
        return builder.append('\n').toString();
    }

    private static boolean isWordPart(char ch) {
        return Character.isUnicodeIdentifierPart(ch) || ch == '$' || ch == '\\' || Character.isSurrogate(ch);
    }

    private static int endOfLine(String source, int start) {
        int end = start;
        while (end < source.length() && !ScriptRuntime.isJSLineTerminator(source.charAt(end))) {
            end++;
        }
        return end;
    }

    /** Whether reading anything of the object, even its prototype, may run script code. */
    public static boolean isProxy(Object object) {
        return object instanceof NativeProxy;
    }

    /** The Java methods that a function stands for, or none if it isn't from Java. */
    public static List<Executable> getOverloads(@Nullable Object function) {
        var overloads = new ArrayList<Executable>();
        if (function instanceof NativeJavaMethod method) {
            for (MemberBox box : method.methods) {
                overloads.add(box.isMethod() ? box.method() : box.ctor());
            }
        }
        return overloads;
    }

    /** The name of a function that comes with Rhino, or null if it isn't one. */
    public static @Nullable String getBuiltInName(@Nullable Object function) {
        boolean isBuiltIn = function instanceof LambdaFunction || function instanceof IdFunctionObject;
        return isBuiltIn ? ((BaseFunction) function).getFunctionName() : null;
    }

    /**
     * The names of a function's parameters, or null if it is a function of Java. Those of Rhino get made-up names, as
     * it only knows how many there are, and not whether a function takes more, like {@code Math.max}.
     */
    public static @Nullable List<String> getParameterNames(Object function) {
        if (getBuiltInName(function) != null) {
            return IntStream.range(0, ((BaseFunction) function).getLength()).mapToObj(i -> "a" + i).toList();
        }
        if (!(function instanceof JSFunction script)) {
            return null;
        }
        var names = new ArrayList<String>();
        for (int i = 0; i < script.getParamCount(); i++) {
            names.add(script.getParamOrVarName(i));
        }
        return names;
    }
}
