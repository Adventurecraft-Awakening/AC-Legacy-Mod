package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.text.LayoutFormatter;
import dev.adventurecraft.awakening.text.StyleSchema;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** {@link CodeTreeTest} has the mistakes of JavaScript. */
class RegExpSyntaxTest {

    @Test
    void findsThePieceOfMistakesInJava() {
        for (String marked : List.of("a«[b-a]»c", "a«)»b", "(a)«\\k<m>»b", "a«{3,1}»b", "a[b[c]]«)»",
            "a\\Q)\\E«)»", "\\Q1(\\E\\\\Q«)»", "\uD83D\uDE00«)»")) {
            int start = marked.indexOf('«');
            int end = marked.indexOf('»') - 1;
            String pattern = marked.replaceAll("[«»]", "");
            var error = assertThrows(PatternSyntaxException.class, () -> Pattern.compile(pattern));
            var mistake = RegExpSyntax.findMistake(error);
            assertEquals(pattern.substring(start, end), pattern.substring(mistake.start(), mistake.end()), marked);
        }
    }

    @Test
    void onlyJavaHasSetsInSets() {
        assertEquals(1, countColors(RegExpSyntax.JAVA, "[a[b]c]"));
        assertEquals(2, countColors(RegExpSyntax.JS, "[a[b]c]"));
    }

    private static int countColors(RegExpSyntax syntax, String pattern) {
        var out = new LayoutFormatter(StyleSchema.DRAWN);
        syntax.highlight(pattern, 0, pattern.length(), out);
        return out.build().spanCount();
    }
}
