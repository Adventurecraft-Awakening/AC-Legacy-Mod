package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.util.FileDisplayUtil;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;

/** What a {@link FilePickerWidget} shows about files, and can sort them by. */
public enum FileColumn {
    NAME("Name") {
        @Override
        public Cell read(Path path) {
            return new Cell(path.getFileName().toString(), 0);
        }
    },
    SIZE("Size") {
        @Override
        public Cell read(Path path) throws IOException {
            long size = Files.size(path);
            return new Cell(FileDisplayUtil.shortLength(size), size);
        }
    },
    MODIFIED("Modified") {
        @Override
        public Cell read(Path path) throws IOException {
            var time = Files.getLastModifiedTime(path);
            return new Cell(LocalDate.ofInstant(time.toInstant(), ZoneId.systemDefault()).toString(), time.toMillis());
        }
    };

    private final String label;

    FileColumn(String label) {
        this.label = label;
    }

    public String getLabel() {
        return this.label;
    }

    /** Reads the value for a file, or null if the file has none. */
    public abstract @Nullable Cell read(Path path) throws IOException;

    /** @param order the number to sort by; files with the same one are sorted by name. */
    public record Cell(String text, long order) {
    }
}
