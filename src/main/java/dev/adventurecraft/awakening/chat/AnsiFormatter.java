package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.Node.Walk;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.image.Rgba;

import java.net.URI;

/**
 * Writes text with ANSI escapes for its style, such as for the chat log on a terminal.
 * Keeps {@code §} codes, so that the log holds the text as it was sent.
 */
public final class AnsiFormatter extends LegacyFormatter {

    private final StringBuilder builder = new StringBuilder();

    public AnsiFormatter() {
        super(true);
    }

    protected @Override Walk accept(CharSequence text, int start, int end) {
        URI link = this.style().get(Style.LINK);
        if (link != null) {
            this.appendLink(link.toASCIIString());
        }

        int before = this.builder.length();
        this.appendStyle(this.style());
        boolean styled = this.builder.length() > before;

        this.builder.append(text, start, end);
        if (styled) {
            this.builder.append("\033[0m");
        }
        if (link != null) {
            this.appendLink("");
        }
        return Walk.CONTINUE;
    }

    /**
     * Links the text that follows, until an empty target ends the link: the OSC 8 escape. Terminals
     * without support for it show only the text.
     */
    private void appendLink(String target) {
        this.builder.append("\033]8;;").append(target).append("\033\\");
    }

    /** Writes an escape for each value that a terminal can show, which leaves out the shadow color. */
    private void appendStyle(Style style) {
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
        if (style.get(Style.BOLD)) {
            this.builder.append("\033[1m");
        }
        if (style.get(Style.ITALIC)) {
            this.builder.append("\033[3m");
        }
        if (style.get(Style.UNDERLINED)) {
            this.builder.append("\033[4m");
        }
        if (style.get(Style.OBFUSCATED)) {
            // Blinks: terminals can't scramble text, and hiding it would make the log unreadable.
            this.builder.append("\033[5m");
        }
        if (style.get(Style.STRIKETHROUGH)) {
            this.builder.append("\033[9m");
        }
    }

    public @Override String toString() {
        return this.builder.toString();
    }
}
