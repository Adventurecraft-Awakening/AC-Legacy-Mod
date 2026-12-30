package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.text.StyleBatch;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;

import java.net.URI;
import java.util.List;

/**
 * Writes text with ANSI escapes for its style, such as for the chat log on a terminal.
 * Keeps {@code §} codes, so that the log holds the text as it was sent.
 */
public final class AnsiFormatter {

    /** The properties that a terminal can show, which leaves out the shadow color. */
    private static final StyleSchema SCHEMA = new StyleSchema(List.of(
        Style.COLOR, Style.BOLD, Style.ITALIC, Style.UNDERLINED, Style.OBFUSCATED, Style.STRIKETHROUGH, Style.LINK));

    private final StringBuilder builder = new StringBuilder();

    private AnsiFormatter() {
    }

    public static String format(Node node) {
        TextLayout layout = LegacyFormatter.layout(node, SCHEMA, true);
        var formatter = new AnsiFormatter();
        for (int i = 0; i < layout.spanCount(); i++) {
            formatter.appendSpan(layout, i);
        }
        return formatter.builder.toString();
    }

    private void appendSpan(TextLayout layout, int span) {
        URI link = layout.styles().get(span, Style.LINK);
        if (link != null) {
            this.appendLink(link.toASCIIString());
        }

        int before = this.builder.length();
        this.appendStyle(layout.styles(), span);
        boolean styled = this.builder.length() > before;

        this.builder.append(layout.text(), layout.spanStart(span), layout.spanEnd(span));
        if (styled) {
            this.builder.append("\033[0m");
        }
        if (link != null) {
            this.appendLink("");
        }
    }

    /**
     * Links the text that follows, until an empty target ends the link: the OSC 8 escape. Terminals
     * without support for it show only the text.
     */
    private void appendLink(String target) {
        this.builder.append("\033]8;;").append(target).append("\033\\");
    }

    private void appendStyle(StyleBatch styles, int row) {
        if (!styles.isNull(row, Style.COLOR)) {
            int color = styles.get(row, Style.COLOR);
            this.builder
                .append("\033[38;2;")
                .append(Rgba.red(color))
                .append(';')
                .append(Rgba.green(color))
                .append(';')
                .append(Rgba.blue(color))
                .append('m');
        }
        if (styles.get(row, Style.BOLD)) {
            this.builder.append("\033[1m");
        }
        if (styles.get(row, Style.ITALIC)) {
            this.builder.append("\033[3m");
        }
        if (styles.get(row, Style.UNDERLINED)) {
            this.builder.append("\033[4m");
        }
        if (styles.get(row, Style.OBFUSCATED)) {
            // Blinks: terminals can't scramble text, and hiding it would make the log unreadable.
            this.builder.append("\033[5m");
        }
        if (styles.get(row, Style.STRIKETHROUGH)) {
            this.builder.append("\033[9m");
        }
    }
}
