package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.dom.Formatter;
import org.mozilla.javascript.RhinoInternals;
import org.mozilla.javascript.Token;

import java.util.List;
import java.util.function.Predicate;

/** Colors a script. */
public final class CodeHighlighter {

    private final Predicate<String> isFromGame;

    /** @param isFromGame whether a name is one that the game gives to scripts */
    public CodeHighlighter(Predicate<String> isFromGame) {
        this.isFromGame = isFromGame;
    }

    public void highlight(String text, Formatter out) {
        List<JsToken> tokens = RhinoInternals.tokenize(text);
        int end = 0;
        for (int i = 0; i < tokens.size(); i++) {
            JsToken token = tokens.get(i);
            int color = switch (token.kind()) {
                case NAME -> {
                    if (i + 1 < tokens.size() && tokens.get(i + 1).type() == Token.LP) {
                        yield CodeColors.FUNCTION;
                    }
                    boolean isMember = i > 0 && tokens.get(i - 1).isDot();
                    yield !isMember && this.isFromGame.test(token.text(text)) ? CodeColors.GAME : 0;
                }
                case KEYWORD -> CodeColors.KEYWORD;
                case STRING, TEMPLATE -> CodeColors.STRING;
                case NUMBER -> CodeColors.NUMBER;
                case REGEXP -> CodeColors.REGEXP;
                case COMMENT -> CodeColors.COMMENT;
                case ERROR -> CodeColors.ERROR;
                case PUNCTUATION -> 0;
            };
            if (color != 0) {
                out.write(text.substring(end, token.start()));
                CodeColors.write(out, token.text(text), color);
                end = token.end();
            }
        }
        out.write(text.substring(end));
    }
}
