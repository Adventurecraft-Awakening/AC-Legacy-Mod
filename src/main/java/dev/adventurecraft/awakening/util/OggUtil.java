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
import java.nio.file.Path;
import java.time.Duration;

public final class OggUtil {

    /** Pages are at most 65307 bytes, so the end of a file with this size has the last one. */
    private static final int TAIL_SIZE = 65536;

    /** Reads how long an Ogg Vorbis file plays from its first and last page, or returns null for other files. */
    public static @Nullable Duration readLength(Path path) throws IOException {
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            if (file.length() == 0) {
                return null; // JOrbis makes no buffer for 0 bytes.
            }
            var page = new Page();
            if (readPages(file, 0, 4096).pageout(page) != 1) {
                return null;
            }
            int rate = readSampleRate(page);
            if (rate <= 0) {
                return null;
            }

            long samples = -1;
            SyncState tail = readPages(file, Math.max(file.length() - TAIL_SIZE, 0), TAIL_SIZE);
            int result;
            while ((result = tail.pageout(page)) != 0) {
                // Negative after skipping bytes, as the tail starts within a page.
                if (result > 0 && page.granulepos() >= 0) {
                    samples = page.granulepos();
                }
            }
            return samples < 0 ? null : Duration.ofMillis(samples * 1000 / rate);
        }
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

    private static int readSampleRate(Page firstPage) {
        var stream = new StreamState();
        stream.init(firstPage.serialno());
        stream.pagein(firstPage);

        var packet = new Packet();
        var info = new Info();
        info.init();
        var comment = new Comment();
        comment.init();
        if (stream.packetout(packet) != 1 || info.synthesis_headerin(comment, packet) < 0) {
            return -1;
        }
        return info.rate;
    }
}
