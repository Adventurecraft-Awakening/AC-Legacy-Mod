package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.FilePathNode;
import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleRule;
import dev.adventurecraft.awakening.image.Rgba;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnsiFormatterTest {

    static final String RESET = "\033[0m";

    static String format(Node node) {
        return AnsiFormatter.format(node);
    }

    static String colored(String text, ChatFormat format) {
        int color = format.color();
        return "\033[38;2;" + Rgba.red(color) + ";" + Rgba.green(color) + ";" + Rgba.blue(color) + "m" + text + RESET;
    }

    @Test
    void plainTextHasNoEscapes() {
        assertEquals("plain", format(Node.text("plain")));
    }

    @Test
    void colorIsWrittenAsRgb() {
        assertEquals("\033[38;2;255;170;0ma" + RESET, format(Node.text("a", ChatFormat.GOLD.toStyle())));
    }

    @ParameterizedTest
    @CsvSource({"BOLD, 1", "ITALIC, 3", "UNDERLINE, 4", "OBFUSCATED, 5", "STRIKETHROUGH, 9"})
    void formatsHaveTheirOwnEscape(ChatFormat format, int code) {
        assertEquals("\033[" + code + "ma" + RESET, format(Node.text("a", format.toStyle())));
    }

    @Test
    void colorAndFormatsCombine() {
        StyleRule rule = ChatFormat.BOLD.apply(ChatFormat.ITALIC.apply(ChatFormat.GOLD.toStyle()));
        assertEquals("\033[38;2;255;170;0m\033[1m\033[3ma" + RESET, format(Node.text("a", rule)));
    }

    @Test
    void codesKeepTheNodesFormats() {
        assertEquals(
            "\033[1ma" + RESET + "\033[38;2;255;85;85m\033[1m§cb" + RESET,
            format(Node.text("a§cb", ChatFormat.BOLD.toStyle()))
        );
    }

    @Test
    void filePathIsAnUnderlinedLinkWithItsName() {
        Path path = Path.of("some dir", "é.png");
        String uri = path.toUri().toASCIIString();
        assertTrue(uri.endsWith("/some%20dir/%C3%A9.png"), uri);

        String open = "\033]8;;" + uri + "\033\\";
        String close = "\033]8;;\033\\";
        assertEquals(
            "at " + open + "\033[4mé.png" + RESET + close + "!",
            format(ListNode.of(Node.text("at "), new FilePathNode(path), Node.text("!")))
        );
        assertEquals(
            open + "\033[1m\033[4mé.png" + RESET + close,
            format(new FilePathNode(path).withStyle(ChatFormat.BOLD.toStyle()))
        );
    }

    @Test
    void runsOfOneStyleShareItsEscape() {
        StyleRule red = ChatFormat.RED.toStyle();
        assertEquals(colored("ab", ChatFormat.RED), format(ListNode.of(Node.text("a", red), Node.text("b", red))));
    }

    @Test
    void shadowColorIsLeftOut() {
        assertEquals("a", format(Node.text("a", StyleRule.of(Style.SHADOW_COLOR, 0xff))));
    }

    @Test
    void codesBecomeEscapesAndStay() {
        assertEquals(
            "a" + colored("§cb", ChatFormat.RED) + colored("§zc", ChatFormat.WHITE),
            format(Node.text("a§cb§zc"))
        );
    }

    @Test
    void resetReturnsToTheNodesColor() {
        assertEquals(colored("§ca", ChatFormat.RED) + "§rb", format(Node.text("§ca§rb")));
        assertEquals(
            colored("a", ChatFormat.GREEN) + colored("§cb", ChatFormat.RED) + colored("§rc", ChatFormat.GREEN),
            format(Node.text("a§cb§rc", ChatFormat.GREEN.toStyle()))
        );
    }
}
