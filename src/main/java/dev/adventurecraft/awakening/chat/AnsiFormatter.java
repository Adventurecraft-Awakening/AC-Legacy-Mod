package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.Node.Walk;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.image.Rgba;

/** Writes text with ANSI escapes for its colors, such as for the chat log on a terminal. */
public final class AnsiFormatter extends LegacyFormatter {

    private final StringBuilder builder = new StringBuilder();

    protected @Override Walk accept(CharSequence text, int start, int end) {
        int before = this.builder.length();
        this.appendStyle(this.style());
        boolean styled = this.builder.length() > before;

        this.builder.append(text, start, end);
        if (styled) {
            this.builder.append("\033[0m");
        }
        return Walk.CONTINUE;
    }

    private void appendStyle(Style style) {
        // TODO: apply remaining style options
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
    }

    public @Override String toString() {
        return this.builder.toString();
    }
}
