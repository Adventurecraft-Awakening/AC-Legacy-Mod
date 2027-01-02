package dev.adventurecraft.awakening.client.gui;

import org.jetbrains.annotations.Nullable;

/** What a {@link ListWidget} shows about its items, and can sort them by. */
public interface ListColumn<T extends ListItem> {

    /** The first column of each list. */
    ListColumn<ListItem> NAME = new ListColumn<>() {
        @Override
        public String getLabel() {
            return "Name";
        }

        @Override
        public String getWidestText() {
            return "";
        }

        @Override
        public Cell getCell(ListItem item) {
            return new Cell(item.name(), 0);
        }
    };

    String getLabel();

    /** Of the usual texts, to choose a width without asking any items. */
    String getWidestText();

    /** Only asked for items that are visible or need sorting. Returns null if the item has no value. */
    @Nullable Cell getCell(T item);

    default String getText(T item) {
        var cell = this.getCell(item);
        return cell == null ? "" : cell.text();
    }

    /** Items without a value come first. */
    default long getOrder(T item) {
        var cell = this.getCell(item);
        return cell == null ? Long.MIN_VALUE : cell.order();
    }

    /** @param order the number to sort by. */
    record Cell(String text, long order) {
    }
}
