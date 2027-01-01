package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.ImageLoader;
import dev.adventurecraft.awakening.layout.Size;
import dev.adventurecraft.awakening.util.FileDisplayUtil;
import dev.adventurecraft.awakening.util.OggUtil;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DateFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

/** What a {@link FilePickerWidget} shows about files, and can sort them by. */
public enum FileColumn {
    NAME("Name", "") {
        @Override
        public Cell read(Path path) {
            return new Cell(path.getFileName().toString(), 0);
        }
    },
    /** Of sounds and music. */
    TITLE("Title", null) {
        @Override
        public @Nullable Cell read(Path path) throws IOException {
            return readTag(path, "TITLE");
        }
    },
    /** Of sounds and music. */
    ARTIST("Artist", null) {
        @Override
        public @Nullable Cell read(Path path) throws IOException {
            return readTag(path, "ARTIST");
        }
    },
    /** Of sounds and music. */
    ALBUM("Album", null) {
        @Override
        public @Nullable Cell read(Path path) throws IOException {
            return readTag(path, "ALBUM");
        }
    },
    /** Of sounds and music. */
    DURATION("Duration", "59.9 s") {
        @Override
        public @Nullable Cell read(Path path) throws IOException {
            Duration duration = OggUtil.readLength(path);
            if (duration == null) {
                return null;
            }
            return new Cell(FileDisplayUtil.shortDuration(duration), duration.toMillis());
        }
    },
    /** Of sounds and music. */
    SOUND_FORMAT("Format", null) {
        @Override
        public @Nullable Cell read(Path path) throws IOException {
            OggUtil.Format format = OggUtil.readFormat(path);
            return format == null ? null : new Cell(format.toDisplayText(), 0);
        }
    },
    /** Of images. */
    DIMENSIONS("Dimensions", "1024x1024") {
        @Override
        public Cell read(Path path) throws IOException {
            Size size = ImageLoader.loadInfo(path.toFile()).size();
            return new Cell(size.w + "x" + size.h, (long) size.w * size.h);
        }
    },
    /** Of images. */
    IMAGE_FORMAT("Format", null) {
        @Override
        public Cell read(Path path) throws IOException {
            ImageFormat format = ImageLoader.loadInfo(path.toFile()).format();
            return new Cell(format.channelNames() + ", " + format.bitDepth() + " bits per channel", 0);
        }
    },
    SIZE("Size", "999.9 kB") {
        @Override
        public Cell read(Path path) throws IOException {
            long size = Files.size(path);
            return new Cell(FileDisplayUtil.shortLength(size), size);
        }

        @Override
        public String describe(Cell cell) {
            return FileDisplayUtil.readableLength(cell.order());
        }
    },
    MODIFIED("Modified", "2000-00-00") {
        @Override
        public Cell read(Path path) throws IOException {
            var time = Files.getLastModifiedTime(path);
            return new Cell(LocalDate.ofInstant(time.toInstant(), ZoneId.systemDefault()).toString(), time.toMillis());
        }

        @Override
        public String describe(Cell cell) {
            return DateFormat.getInstance().format(new Date(cell.order()));
        }
    };

    private final String label;
    private final @Nullable String widestText;

    /** @param widestText null to show it only in the tooltip. */
    FileColumn(String label, @Nullable String widestText) {
        this.label = label;
        this.widestText = widestText;
    }

    public String getLabel() {
        return this.label;
    }

    public boolean isOnlyInTooltip() {
        return this.widestText == null;
    }

    /** Of the usual texts, to choose a width without reading any files. Null if it is only in the tooltip. */
    public @Nullable String getWidestText() {
        return this.widestText;
    }

    /** The text for a tooltip, which has more space. */
    public String describe(Cell cell) {
        return cell.text();
    }

    /** Reads the value for a file, or null if the file has none. */
    public abstract @Nullable Cell read(Path path) throws IOException;

    private static @Nullable Cell readTag(Path path, String name) throws IOException {
        String value = OggUtil.readTag(path, name);
        return value == null ? null : new Cell(value, 0);
    }

    /** @param order the number to sort by. */
    public record Cell(String text, long order) {
    }
}
