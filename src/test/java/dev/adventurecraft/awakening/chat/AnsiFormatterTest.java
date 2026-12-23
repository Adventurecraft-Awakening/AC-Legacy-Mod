package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleRule;
import dev.adventurecraft.awakening.image.Rgba;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AnsiFormatterTest {

    static final String RESET = "\033[0m";

    static String format(Node node) {
        var formatter = new AnsiFormatter();
        node.display(formatter);
        return formatter.toString();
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
