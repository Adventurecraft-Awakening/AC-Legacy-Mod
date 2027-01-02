package dev.adventurecraft.awakening.js;

import dev.adventurecraft.awakening.script.Script;
import dev.adventurecraft.awakening.text.LayoutFormatter;
import dev.adventurecraft.awakening.text.StyleSchema;
import org.junit.jupiter.api.Test;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.ast.Scope;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CodeTreeTest {

    private static String highlight(CodeTree tree) {
        var out = new LayoutFormatter(StyleSchema.DRAWN);
        CodeHighlighter.highlight(tree, _ -> CodeColors.GAME, out);
        return out.build().text();
    }

    @Test
    void visitsCatchWithoutVariable() {
        assertEquals("try {} catch {}", highlight(CodeTree.parse("try {} catch {}")));
    }

    @Test
    void colorsLongRegularExpressions() {
        String code = "/[" + "a".repeat(20_000) + "]/";
        assertEquals(code, highlight(CodeTree.parse(code)));
    }

    @Test
    void findsTextThatIsNotClosed() {
        for (String text : List.of("'a", "`a", "/a", "'\\u")) {
            assertEquals(0, CodeTree.parse(text).openText(), text);
            assertEquals(2, CodeTree.parse("f(" + text).openText(), text);
        }
        assertEquals(7, CodeTree.parse("f() 'a'").openText()); // An error, but closed.
    }

    @Test
    void findsMistakesButNotWhatIsUnfinished() {
        for (String code : List.of("f(1 [2])", "a [#] b", "a [b] c", "if (a [b]) c()", "x = [/a/]q", "foo[)] + 1",
            "{a: 1, b [#]}", "{f(1 [2])}", "{a: 1, b: 2 [3]}", "{a: 1, b: f[)]}", "{ if (a) b [#] }",
            "{a: 1[)]")) {
            var mistake = CodeTree.parse(code.replaceAll("[\\[\\]]", "")).mistakes().getFirst();
            assertEquals(code.indexOf('['), mistake.start(), code);
            assertEquals(code.indexOf(']') - 1, mistake.end(), code);
        }
        for (String code : List.of("f(1, 2", "world.", "x = 'a b", "x = /a b", "1 + ", "if (a) {", "f(1 + 2)",
            "{a: 1, b: 2}", "{a: 1, b: ", "{'a': {b: 1, c", "{a = 5}", "{a / 2}", "{} /a/")) {
            assertEquals(List.of(), CodeTree.parse(code).mistakes(), code);
        }
    }

    @Test
    void findsMistakesInRegularExpressions() {
        try (Context context = new Script.CustomContextFactory().enterContext()) {
            // The piece with the mistake, or all if Rhino doesn't tell.
            for (String code : List.of("x = /a*<*>/g + /b/", "/(a|<[b-a]>)/", "/a<)>b/", "/a<b{3,1}>c/", "/a<\\c{3,1}>/",
                "</(?<n>a)\\k<m>/>")) {
                int start = code.indexOf('<');
                int end = code.lastIndexOf('>') - 1;
                String script = code.substring(0, start) + code.substring(start + 1, end + 1) + code.substring(end + 2);
                var mistake = CodeTree.parse(script).checkRegExps(context).mistakes().getFirst();
                assertEquals(code.substring(start + 1, end + 1), script.substring(mistake.start(), mistake.end()));
            }
            // The last one has too many groups in groups to check.
            for (String code : List.of("/[a-\uD83D\uDE00]/", "/(a", "{f(a = /(a)/) {}}", "{f: (a = /(a)/) => a}",
                "/" + "(".repeat(100_000) + "/")) {
                assertEquals(List.of(), CodeTree.parse(code).checkRegExps(context).mistakes());
            }
        }
    }

    /** As a block, a line that starts with a brace has a statement at the start. */
    @Test
    void readsAnObjectOnlyWhereEvalDoes() {
        for (String code : List.of("{}", "{a: 1}", "{a: 1}.a + 1", "{f(a = 1) {}}", "{a = 5}", "{a / 2}", "{} /a/", "{a: 1}; 2",
            "{a}", "{ f(); a }", "{a: 1}\n[1]")) {
            boolean isBlock = CodeTree.parse(code).root().getFirstChild() instanceof Scope;
            assertEquals(CodeSite.preferObject(code).equals(code), isBlock, code);
        }
    }

    @Test
    void neverFailsOrChangesTheText() {
        String[] parts = {
            "a", "world", ".", "?.", "(", ")", "[", "]", "{", "}", "`", "${", "'", "\"", "/", "/*", "*/", "//", "\\",
            "\\u", "\\u0061", "\n", "\r", " ", "0", "0x", "1e", "1n", ".5", "=>", "=", "+", "-->", "<!--", "@", "#",
            "\u00a7", "\u2028", "\uD83D", "\uFEFF", "\u200D", "if", "this", ",", ";", ":", "...", "var ", "for (",
            "of ", "do ", "switch (a) {", "case ", "try {", "catch", "finally", "function ", "return ", "new ", "get "
        };
        var random = new Random(188);
        for (int run = 0; run < 20_000; run++) {
            var source = new StringBuilder();
            for (int i = random.nextInt(12); i >= 0; i--) {
                source.append(parts[random.nextInt(parts.length)]);
            }
            CodeTree tree = CodeTree.parse(source.toString());
            assertEquals(tree.source(), highlight(tree));
            CodeSite.locate(tree, random.nextInt(tree.source().length() + 1));
        }
    }
}
