package dev.adventurecraft.awakening.common;

import dev.adventurecraft.awakening.dom.MutableNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import net.minecraft.client.gui.Font;

import java.util.ArrayList;

public class AC_ChatMessage {

    public final Node content;
    public final long timestamp;

    public final ArrayList<Line> lines;
    public int width;
    public int height;
    public int maxWidth;
    /** The revision of a {@link MutableNode} content when the lines were built. */
    private int builtRevision;

    public AC_ChatMessage(Node content, long timestamp) {
        this.content = content;
        this.timestamp = timestamp;
        this.lines = new ArrayList<>();
    }

    public long getAgeInMillis() {
        return System.currentTimeMillis() - this.timestamp;
    }

    /**
     * Whether the lines must be rebuilt: for another width, or because a {@link MutableNode}
     * content changed. A mutable node nested inside the content is not noticed.
     */
    public boolean needsRebuild(int maxWidth) {
        return this.maxWidth != maxWidth
            || (this.content instanceof MutableNode node && node.revision() != this.builtRevision);
    }

    public void rebuild(Font font, int maxWidth) {
        if (this.content instanceof MutableNode node) {
            this.builtRevision = node.revision();
        }
        final String text = this.content.getString();
        final int textLength = text.length();
        final var exFont = (ExTextRenderer) font;

        int offset = 0;
        int width = 0;
        int height = 0;

        this.lines.clear();
        do {
            TextRect rect = exFont.measureText(text, offset, textLength, maxWidth, true);
            if (rect.charCount() == 0) {
                break;
            }

            int lineEnd = offset + rect.charCount();
            int last = lineEnd - 1;
            if (last > 0 && last < text.length() && text.charAt(last) == '\n') {
                lineEnd -= 1;
            }

            this.lines.add(new Line(text.substring(offset, lineEnd), rect.width()));

            offset += rect.charCount();
            width = Math.max(rect.width(), width);
            height += 9;
        }
        while (true);

        this.width = width;
        this.height = height;
        this.maxWidth = maxWidth;
    }

    public record Line(CharSequence content, int width) {
    }
}
