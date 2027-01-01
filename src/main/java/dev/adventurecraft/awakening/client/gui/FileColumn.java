package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.image.ImageLoader;
import dev.adventurecraft.awakening.layout.Size;
import dev.adventurecraft.awakening.util.FileDisplayUtil;
import dev.adventurecraft.awakening.util.OggUtil;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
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
    /** Of sounds and music. */
    LENGTH("Length") {
        @Override
        public @Nullable Cell read(Path path) throws IOException {
            Duration length = OggUtil.readLength(path);
            if (length == null) {
                return null;
            }
            String text = length.toMinutes() == 0
                ? "%.1f s".formatted(length.toMillis() / 1000.0)
                : "%d:%02d".formatted(length.toMinutes(), length.toSecondsPart());
            return new Cell(text, length.toMillis());
        }
    },
    /** Of images. */
    PIXELS("Pixels") {
        @Override
        public Cell read(Path path) throws IOException {
            Size size = ImageLoader.loadSize(path.toFile());
            return new Cell(size.w + "x" + size.h, (long) size.w * size.h);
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
