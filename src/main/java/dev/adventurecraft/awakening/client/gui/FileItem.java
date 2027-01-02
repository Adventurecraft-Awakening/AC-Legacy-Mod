package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.util.FileDisplayUtil;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;

/** A file in a {@link FilePickerWidget}. */
public final class FileItem implements ListItem {

    private final Path file;
    private final String name;
    private final TextLayout displayName;
    private final String key;
    private final Map<FileColumn, ListColumn.Cell> cells = new EnumMap<>(FileColumn.class);

    public FileItem(Path file, String key) {
        this.file = file;
        this.name = file.getFileName().toString();
        this.displayName = FileDisplayUtil.colorizePath(file.getFileName());
        this.key = key;
    }

    public Path file() {
        return this.file;
    }

    @Override
    public String name() {
        return this.name;
    }

    @Override
    public TextLayout displayName() {
        return this.displayName;
    }

    @Override
    public String key() {
        return this.key;
    }

    /** Reads the file the first time. */
    @Nullable ListColumn.Cell getCell(FileColumn column) {
        if (!this.cells.containsKey(column)) {
            this.cells.put(column, this.readCell(column));
        }
        return this.cells.get(column);
    }

    private @Nullable ListColumn.Cell readCell(FileColumn column) {
        try {
            return column.read(this.file);
        }
        catch (IOException ex) {
            // The file can still be picked, its cell stays empty.
            ACMod.LOGGER.warn("Failed to read {} of \"{}\".", column, this.file, ex);
            return null;
        }
    }
}
