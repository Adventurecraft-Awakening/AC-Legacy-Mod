package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.text.TextLayout;

/** What a row of a {@link ListWidget} stands for. */
public interface ListItem {

    /** Searched, and sorted by. */
    String name();

    /** The same text as the name, in its colors. Asked for each time that the row is drawn. */
    TextLayout displayName();

    /** Tells the item from others in the list. */
    String key();
}
