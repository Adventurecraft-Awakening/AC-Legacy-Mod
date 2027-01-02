package dev.adventurecraft.awakening.util;

import com.jcraft.jogg.Packet;
import com.jcraft.jogg.Page;
import com.jcraft.jogg.StreamState;
import com.jcraft.jogg.SyncState;
import com.jcraft.jorbis.Comment;
import com.jcraft.jorbis.Info;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.time.Duration;

public final class OggUtil {

    /** Pages are at most 65307 bytes, so the end of a file with this size has the last one. */
    private static final int TAIL_SIZE = 65536;

    /** Tags are at the start of a file, and are much smaller than this unless they contain a picture. */
    private static final int TAGS_SIZE = 65536;

    /** In the first packet, after its type, "vorbis", version, channels, sample rate and highest bit rate. */
    private static final int NOMINAL_BIT_RATE_OFFSET = 1 + 6 + 4 + 1 + 4 + 4;

    /** Reads how long an Ogg Vorbis file plays from its first and last page, or returns null for other files. */
    public static @Nullable Duration readLength(Path path) throws IOException {
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            Format format = readFormat(file);
            if (format == null) {
                return null;
            }

            var page = new Page();
            long samples = -1;
            SyncState tail = readPages(file, Math.max(file.length() - TAIL_SIZE, 0), TAIL_SIZE);
            int result;
            while ((result = tail.pageout(page)) != 0) {
                // Negative after skipping bytes, as the tail starts within a page.
                if (result > 0 && page.granulepos() >= 0) {
                    samples = page.granulepos();
                }
            }
            return samples < 0 ? null : Duration.ofMillis(samples * 1000 / format.sampleRate());
        }
    }

    /** Reads the format of an Ogg Vorbis file from its first page, or returns null for other files. */
    public static @Nullable Format readFormat(Path path) throws IOException {
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            return readFormat(file);
        }
    }

    private static @Nullable Format readFormat(RandomAccessFile file) throws IOException {
        if (file.length() == 0) {
            return null; // JOrbis makes no buffer for 0 bytes.
        }
        var page = new Page();
        if (readPages(file, 0, 4096).pageout(page) != 1) {
            return null;
        }
        return parseFormat(page);
    }

    /**
     * Reads a tag of an Ogg Vorbis file, or returns null if it has none, or if the tags don't fit in {@link #TAGS_SIZE}.
     *
     * @param name such as "TITLE", in any case.
     */
    public static @Nullable String readTag(Path path, String name) throws IOException {
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            Comment comment = readComment(file);
            String value = comment == null ? null : comment.query(name);
            return value == null || value.isBlank() ? null : value.strip();
        }
    }

    /** Reads the second packet, which has the tags. */
    private static @Nullable Comment readComment(RandomAccessFile file) throws IOException {
        if (file.length() == 0) {
            return null; // JOrbis makes no buffer for 0 bytes.
        }
        var info = new Info();
        info.init();
        var comment = new Comment();
        comment.init();

        SyncState sync = readPages(file, 0, TAGS_SIZE);
        var stream = new StreamState();
        var page = new Page();
        var packet = new Packet();
        int packetCount = 0;
        while (sync.pageout(page) == 1) {
            if (packetCount == 0) {
                stream.init(page.serialno());
            }
            stream.pagein(page);
            while (stream.packetout(packet) == 1) {
                if (info.synthesis_headerin(comment, packet) < 0) {
                    return null;
                }
                packetCount++;
                if (packetCount == 2) {
                    return comment;
                }
            }
        }
        return null;
    }

    private static SyncState readPages(RandomAccessFile file, long offset, int maxSize) throws IOException {
        int size = (int) Math.min(file.length() - offset, maxSize);
        var sync = new SyncState();
        sync.init();
        int start = sync.buffer(size);
        file.seek(offset);
        file.readFully(sync.data, start, size);
        sync.wrote(size);
        return sync;
    }

    private static @Nullable Format parseFormat(Page firstPage) {
        var stream = new StreamState();
        stream.init(firstPage.serialno());
        stream.pagein(firstPage);

        var packet = new Packet();
        var info = new Info();
        info.init();
        var comment = new Comment();
        comment.init();
        if (stream.packetout(packet) != 1 || info.synthesis_headerin(comment, packet) < 0) {
            return null;
        }
        if (info.rate <= 0) {
            return null;
        }
        // JOrbis reads this too, but keeps it in a field that isn't public.
        int bitRate = ByteBuffer.wrap(packet.packet_base)
            .order(ByteOrder.LITTLE_ENDIAN)
            .getInt(packet.packet + NOMINAL_BIT_RATE_OFFSET);
        return new Format(info.channels, info.rate, bitRate);
    }

    /** @param bitRate what the encoder aimed for in bits per second, or not positive if it didn't say. */
    public record Format(int channels, int sampleRate, int bitRate) {

        /** Such as "Stereo, 44.1 kHz, ~128 kbit/s". */
        public String toDisplayText() {
            String layout = switch (this.channels) {
                case 1 -> "Mono";
                case 2 -> "Stereo";
                default -> this.channels + " channels";
            };
            String text = layout + ", " + NumberFormat.getInstance().format(this.sampleRate / 1000.0) + " kHz";
            return this.bitRate > 0 ? text + ", ~" + Math.round(this.bitRate / 1000.0) + " kbit/s" : text;
        }
    }
}
