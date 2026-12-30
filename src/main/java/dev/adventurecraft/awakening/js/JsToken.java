package dev.adventurecraft.awakening.js;

import org.mozilla.javascript.Token;

import java.util.List;

/**
 * A piece of a script.
 *
 * @param type one of Rhino's {@link Token} types
 */
public record JsToken(Kind kind, int type, int start, int end) {

    public enum Kind {
        NAME,
        KEYWORD,
        STRING,
        /** A part of a template, with its backtick, and with the braces around an expression in it. */
        TEMPLATE,
        NUMBER,
        REGEXP,
        COMMENT,
        PUNCTUATION,
        ERROR
    }

    public String text(String source) {
        return source.substring(this.start, this.end);
    }

    /** Whether it is made of letters, so that typing more of them would change it. */
    public boolean isWord() {
        return this.kind == Kind.NAME || this.kind == Kind.KEYWORD;
    }

    public boolean isDot() {
        // Two dots are one token, as in "world..x", where a name is missing.
        return this.type == Token.DOT || this.type == Token.QUESTION_DOT || this.type == Token.DOTDOT;
    }

    /**
     * Whether the last token ends a value, so that an operator follows and not another value. A guess, as only a
     * parser knows for sure: {@code if (a) /b/} looks like a division.
     */
    public static boolean endsValue(List<JsToken> tokens) {
        int index = tokens.size() - 1;
        while (index >= 0 && tokens.get(index).kind == Kind.COMMENT) {
            index--;
        }
        if (index < 0) {
            return false;
        }
        JsToken last = tokens.get(index);
        return switch (last.kind) {
            case NAME, STRING, NUMBER, REGEXP -> true;
            case TEMPLATE -> last.type != Token.TEMPLATE_LITERAL_SUBST;
            case KEYWORD -> switch (last.type) {
                case Token.THIS, Token.SUPER, Token.NULL, Token.UNDEFINED, Token.TRUE, Token.FALSE -> true;
                default -> false;
            };
            case PUNCTUATION -> switch (last.type) {
                case Token.RP, Token.RB, Token.RC -> true;
                case Token.INC, Token.DEC -> endsValue(tokens.subList(0, index)); // "a++", but not "++a".
                default -> false;
            };
            case COMMENT, ERROR -> false;
        };
    }
}
