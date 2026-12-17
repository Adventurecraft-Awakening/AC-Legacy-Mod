package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.common.TextRendererState;
import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Node.Walk;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.util.HexConvert;

/** Writes text with ANSI escapes for its colors, such as for the chat log on a terminal. */
public final class AnsiFormatter extends Formatter {

    private static final String[] CODE_TO_ANSI_SEQUENCE = new String[] {
        // Regular
        "\033[0;30m", // BLACK
        "\033[0;34m", // BLUE
        "\033[0;32m", // GREEN
        "\033[0;36m", // CYAN
        "\033[0;31m", // RED
        "\033[0;35m", // PURPLE
        "\033[0;33m", // YELLOW
        "\033[0;37m", // WHITE

        // High Intensity
        "\033[0;90m", // BLACK
        "\033[0;94m", // BLUE
        "\033[0;92m", // GREEN
        "\033[0;96m", // CYAN
        "\033[0;91m", // RED
        "\033[0;95m", // PURPLE
        "\033[0;93m", // YELLOW
        "\033[0;97m", // WHITE
    };

    private final StringBuilder builder = new StringBuilder();

    protected @Override Walk accept(CharSequence text) {
        // TODO: apply remaining style options
        Style style = this.style();
        if (!style.isNull(Style.COLOR)) {
            int color = style.get(Style.COLOR);
            this.builder
                .append("\033[38;2;")
                .append(Rgba.red(color))
                .append(';')
                .append(Rgba.green(color))
                .append(';')
                .append(Rgba.blue(color))
                .append('m');
        }
        // TODO: do color-code conversion at higher levels to avoid overhead here
        colorCodesToAnsi(text, 0, text.length(), this.builder);
        this.builder.append("\033[0m");
        return Walk.CONTINUE;
    }

    public @Override String toString() {
        return this.builder.toString();
    }

    private static void colorCodesToAnsi(CharSequence text, int start, int end, StringBuilder builder) {
        TextRendererState.validateCharSequence(text, start, end);
        for (int i = start; i < end; ++i) {
            char c = text.charAt(i);
            if (end > i + 1 && c == '§') {
                int colorIndex = HexConvert.fromHexDigit(text.charAt(i + 1));
                if (colorIndex < 0 || colorIndex > 15) {
                    colorIndex = 15;
                }

                String sequence = CODE_TO_ANSI_SEQUENCE[colorIndex];
                builder.append(sequence);
                i++;
                continue;
            }
            builder.append(c);
        }
    }
}
