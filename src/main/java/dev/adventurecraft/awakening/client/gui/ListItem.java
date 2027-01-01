package dev.adventurecraft.awakening.client.gui;

/** What a row of a {@link ListWidget} stands for. */
public interface ListItem {

    /** Searched, and sorted by. */
    String name();

    /** The name with style codes. Asked for each time that the row is drawn. */
    String displayName();

    /** What the screen saves when the item is picked. */
    String savedValue();
}
