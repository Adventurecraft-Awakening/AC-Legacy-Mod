package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.image.Rgba;
import org.junit.jupiter.api.Test;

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

    @Test
    void codesBecomeEscapes() {
        assertEquals(
            "a" + colored("b", ChatFormat.RED) + colored("c", ChatFormat.WHITE),
            format(Node.text("a§cb§zc"))
        );
    }

    @Test
    void resetReturnsToTheNodesColor() {
        assertEquals(colored("a", ChatFormat.RED) + "b", format(Node.text("§ca§rb")));
        assertEquals(
            colored("a", ChatFormat.GREEN) + colored("b", ChatFormat.RED) + colored("c", ChatFormat.GREEN),
            format(Node.text("a§cb§rc", ChatFormat.GREEN.toStyle()))
        );
    }
}
