package dev.adventurecraft.awakening.common;

import dev.adventurecraft.awakening.dom.MutableNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.text.LineBreaker;
import dev.adventurecraft.awakening.text.RunStyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.text.TextLine;
import net.minecraft.client.gui.Font;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class AC_ChatMessage {

    /** The properties chat draws; a change in another one starts no span. */
    public static final RunStyleSchema RUN_SCHEMA = new RunStyleSchema(List.of(Style.COLOR, Style.SHADOW_COLOR));

    public final Node content;
    public final long timestamp;

    private @Nullable TextLayout layout;
    private List<TextLine> lines = List.of();
    private int maxWidth;
    /** The revision of a {@link MutableNode} content when the layout was built. */
    private int builtRevision;

    public AC_ChatMessage(Node content, long timestamp) {
        this.content = content;
        this.timestamp = timestamp;
    }

    public long getAgeInMillis() {
        return System.currentTimeMillis() - this.timestamp;
    }

    /** The layout from the last {@link #rebuild}. */
    public TextLayout layout() {
        if (this.layout == null) {
            throw new IllegalStateException("The message has not been built.");
        }
        return this.layout;
    }

    public List<TextLine> lines() {
        return this.lines;
    }

    /**
     * Whether the lines must be rebuilt: for another width, or because a {@link MutableNode}
     * content changed. A mutable node nested inside the content is not noticed.
     */
    public boolean needsRebuild(int maxWidth) {
        return this.layout == null || this.maxWidth != maxWidth || this.contentChanged();
    }

    private boolean contentChanged() {
        return this.content instanceof MutableNode node && node.revision() != this.builtRevision;
    }

    /** Walks the content again only if it changed; another width only breaks the lines again. */
    public void rebuild(Font font, int maxWidth) {
        boolean relayout = this.layout == null || this.contentChanged();
        if (relayout) {
            if (this.content instanceof MutableNode node) {
                this.builtRevision = node.revision();
            }
            this.layout = TextLayout.of(this.content, RUN_SCHEMA);
        }
        if (relayout || this.maxWidth != maxWidth) {
            this.lines = LineBreaker.split(this.layout, (ExTextRenderer) font, maxWidth);
            this.maxWidth = maxWidth;
        }
    }
}
