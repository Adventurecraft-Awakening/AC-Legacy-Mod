package dev.adventurecraft.awakening.js;

import org.junit.jupiter.api.Test;
import org.mozilla.javascript.RhinoInternals;

import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsTokenTest {

    /** Joins the tokens as "kind:text", with the first letter of the kind. */
    private static String scan(String source) {
        return RhinoInternals.tokenize(source).stream()
            .map(token -> token.kind().name().charAt(0) + ":" + token.text(source))
            .collect(Collectors.joining(" "));
    }

    @Test
    void splitsCode() {
        assertEquals("K:var N:a P:= N:world P:. N:add P:( S:'Pig' P:, N:1.5 P:) P:; C:// hi",
            scan("var a = world.add('Pig', 1.5); // hi"));
        assertEquals("N:a P:?. N:b P:=> N:0xFF", scan("a?.b=>0xFF"));
        assertEquals("C:/* b */ N:c", scan("/* b */c"));
    }

    @Test
    void endsAtTheEndOfTheInput() {
        for (String text : List.of("world", "42", "3.", "'text'", "`text`", "/re/g", "// text", "+=")) {
            var tokens = RhinoInternals.tokenize(text);
            assertEquals(1, tokens.size(), text);
            assertEquals(new JsToken(tokens.getFirst().kind(), tokens.getFirst().type(), 0, text.length()),
                tokens.getFirst());
        }
    }

    @Test
    void tellsRegularExpressionsFromDivisions() {
        assertEquals("K:if P:( R:/a\\/[/]b/g P:. N:test P:( N:x P:) P:)", scan("if (/a\\/[/]b/g.test(x))"));
        assertEquals("N:a P:/ N:b P:/ N:c", scan("a / b / c"));
        assertEquals("N:a P:++ P:/ N:b P:/ N:c", scan("a++ / b / c"));
        assertEquals("N:a P:/= N:2 P:; N:b P:= R:/=x/", scan("a /= 2; b = /=x/"));
    }

    @Test
    void splitsTemplates() {
        assertEquals("T:`x${ N:a P:+ T:`n${ N:1 T:}` T:}y` P:+ N:2", scan("`x${a + `n${1}`}y` + 2"));
        assertEquals("T:`${ P:{ N:a P:} T:}`", scan("`${{a}}`"));
    }

    @Test
    void takesWhatIsNotClosed() {
        assertEquals("N:a P:= S:'open text", scan("a = 'open text"));
        assertEquals("S:'open N:b", scan("'open\nb"));
        assertEquals("T:`open", scan("`open"));
        assertEquals("T:`${ N:a", scan("`${a"));
        assertEquals("C:/* open", scan("/* open"));
        assertEquals("P:= R:/open", scan("= /open"));
        assertEquals("S:'\\u?' P:+ N:a", scan("'\\u?' + a"));
    }

    @Test
    void countsCharsNotCodePoints() {
        assertEquals("S:'\uD83D\uDE00' P:+ N:a", scan("'\uD83D\uDE00' + a"));
    }

    @Test
    void neverFailsOrOverlaps() {
        String[] parts = {
            "a", "world", ".", "?.", "(", ")", "[", "]", "{", "}", "`", "${", "'", "\"", "/", "/*", "*/", "//", "\\",
            "\\u", "\\u0061", "\n", "\r", " ", "0", "0x", "1e", "1n", ".5", "=>", "=", "+", "-->", "<!--", "@", "#",
            "\u00a7", "\u2028", "\uD83D", "\uFEFF", "\u200D", "if", "this", ",", ";", ":", "..."
        };
        var random = new Random(188);
        for (int run = 0; run < 20_000; run++) {
            var source = new StringBuilder();
            for (int i = random.nextInt(12); i >= 0; i--) {
                source.append(parts[random.nextInt(parts.length)]);
            }
            String text = source.toString();
            int end = 0;
            for (JsToken token : RhinoInternals.tokenize(text)) {
                assertTrue(token.start() >= end && token.end() > token.start() && token.end() <= text.length(),
                    () -> token + " in " + escape(text));
                end = token.end();
            }
        }
    }

    private static String escape(String text) {
        return text.chars().mapToObj(ch -> ch < 127 && ch >= 32 ? "" + (char) ch : "\\u%04x".formatted(ch))
            .collect(Collectors.joining());
    }
}
