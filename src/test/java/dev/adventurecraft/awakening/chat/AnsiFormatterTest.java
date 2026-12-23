package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.Node;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AnsiFormatterTest {

    static final String RESET = "\033[0m";

    static String format(Node node) {
        var formatter = new AnsiFormatter();
        node.display(formatter);
        return formatter.toString();
    }

    @Test
    void codesBecomeEscapes() {
        assertEquals("a\033[0;91mb\033[0;97mc" + RESET, format(Node.text("a§cb§zc")));
    }

    @Test
    void resetReturnsToTheNodesColor() {
        assertEquals("\033[0;91ma" + RESET + "b" + RESET, format(Node.text("§ca§rb")));

        String green = "\033[38;2;85;255;85m";
        assertEquals(
            green + "a\033[0;91mb" + RESET + green + "c" + RESET,
            format(Node.text("a§cb§rc", ChatFormat.GREEN.toStyle()))
        );
    }
}
