import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.ImageLoadOptions;
import dev.adventurecraft.awakening.image.ImageLoader;
import dev.adventurecraft.awakening.image.ImageWriter;
import dev.adventurecraft.awakening.layout.IntRect;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.WritableByteChannel;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Encodes images with ImageWriter, decodes them with ImageLoader and compares the pixels. Covers
 * RGB and RGBA, slices whose stride is wider than their rows (their buffer ends right after the
 * last row's pixels), images stored bottom row first, a channel that fails, and several threads writing at once (they share one
 * stb callback).
 * <p>
 * Usage: java -cp <mod classes>:<lwjgl jars> scripts/ImageWriterRoundTrip.java
 */
public class ImageWriterRoundTrip {

    public static void main(String[] args)
        throws Exception {
        roundTrip("RGBA 37x23", pattern(37, 23, ImageFormat.RGBA_U8));
        roundTrip("RGB 37x23", pattern(37, 23, ImageFormat.RGB_U8));
        roundTrip("RGBA slice 20x10 of 37x23", pattern(37, 23, ImageFormat.RGBA_U8).slice(new IntRect(5, 7, 20, 10)));
        roundTrip("RGB slice 1x1 at the last pixel", pattern(37, 23, ImageFormat.RGB_U8).slice(new IntRect(36, 22, 1, 1)));

        roundTrip("RGB 37x23 bottom-up", pattern(37, 23, ImageFormat.RGB_U8), true);
        roundTrip("RGBA slice 20x10 of 37x23 bottom-up",
            pattern(37, 23, ImageFormat.RGBA_U8).slice(new IntRect(5, 7, 20, 10)), true);
        roundTrip("RGB 37x1 bottom-up", pattern(37, 1, ImageFormat.RGB_U8), true);

        // stb encodes the whole file in memory and calls back once, so fail on the first write.
        // The IOException must come back as the cause.
        var failing = new WritableByteChannel() {
            int writes = 0;

            public int write(ByteBuffer src)
                throws IOException {
                writes++;
                throw new IOException("planned failure");
            }

            public boolean isOpen() {
                return true;
            }

            public void close() {
            }
        };
        try {
            ImageWriter.writePng(pattern(256, 256, ImageFormat.RGBA_U8), failing);
            throw new AssertionError("failing channel: no exception");
        }
        catch (IOException ex) {
            if (ex.getCause() == null || !"planned failure".equals(ex.getCause().getMessage())) {
                throw new AssertionError("failing channel: wrong cause", ex);
            }
            System.out.println("ok  failing channel: " + ex.getMessage() + " <- " + ex.getCause().getMessage()
                + " (" + failing.writes + " write calls)");
        }

        // Concurrent writers share the static callback; each must get its own bytes back.
        ExecutorService pool = Executors.newFixedThreadPool(4);
        var futures = new ArrayList<Future<?>>();
        for (int i = 0; i < 64; i++) {
            int size = 16 + i;
            futures.add(pool.submit(() -> {
                roundTrip(null, pattern(size, size + 3, ImageFormat.RGBA_U8));
                return null;
            }));
        }
        for (var f : futures) {
            f.get();
        }
        pool.shutdown();
        System.out.println("ok  64 round trips on 4 threads");
    }

    static ImageBuffer pattern(int w, int h, ImageFormat format) {
        var image = ImageBuffer.create(w, h, format);
        ByteBuffer buf = image.getBuffer();
        for (int i = 0; i < buf.limit(); i++) {
            buf.put(i, (byte) (i * 31 + (i >> 7)));
        }
        return image;
    }

    static void roundTrip(String name, ImageBuffer image)
        throws IOException {
        roundTrip(name, image, false);
    }

    static void roundTrip(String name, ImageBuffer image, boolean bottomUp)
        throws IOException {
        var out = new ByteArrayOutputStream();
        ImageWriter.writePng(image, Channels.newChannel(out), bottomUp);
        ImageBuffer back = ImageLoader.load(
            new ByteArrayInputStream(out.toByteArray()), ImageLoadOptions.withFormat(image.getFormat()));

        if (back.getWidth() != image.getWidth() || back.getHeight() != image.getHeight()) {
            throw new AssertionError(name + ": size differs");
        }
        int rowBytes = image.getFormat().getByteStride(image.getWidth());
        for (int y = 0; y < image.getHeight(); y++) {
            int srcY = bottomUp ? image.getHeight() - 1 - y : y;
            if (image.getRowSlice(srcY).slice(0, rowBytes).mismatch(back.getRowSlice(y).slice(0, rowBytes)) != -1) {
                throw new AssertionError(name + ": row " + y + " differs");
            }
        }
        if (name != null) {
            System.out.println("ok  " + name + " (" + out.size() + " bytes)");
        }
    }
}
