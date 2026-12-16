package dev.adventurecraft.awakening.client;

import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.ImageWriter;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Takes screenshots in place of vanilla's Screenshot.grab: the framebuffer is read on the render
 * thread, and the PNG is encoded and written on a background thread.
 */
public final class ScreenshotSaver {

    private static final DateTimeFormatter NAME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss");

    // One thread, so saves run in order and two of them cannot pick the same file name.
    // A daemon thread does not keep the game running, so quitting right after a screenshot
    // can cut its save short.
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().name("Screenshot saver").daemon().factory());

    private ScreenshotSaver() {
    }

    /**
     * Reads the framebuffer and saves it as a PNG in {@code <gameDir>/screenshots}, named after
     * the current time as vanilla does. Call on the render thread; the file name is picked and
     * the file written on the saver thread.
     *
     * @return the path, once the file is written.
     */
    public static CompletableFuture<Path> grab(Path gameDir, int width, int height) {
        var image = ImageBuffer.create(width, height, ImageFormat.RGB_U8);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glReadPixels(0, 0, width, height, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, image.getBuffer());

        String name = NAME_FORMAT.format(LocalDateTime.now());
        Path dir = gameDir.resolve("screenshots");
        return CompletableFuture.supplyAsync(() -> {
            try {
                Path path = pickPath(dir, name);
                save(path, image);
                return path;
            }
            catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }, EXECUTOR);
    }

    private static Path pickPath(Path dir, String name)
        throws IOException {
        Files.createDirectories(dir);
        for (int n = 1; ; n++) {
            Path path = dir.resolve(name + (n == 1 ? "" : "_" + n) + ".png");
            if (!Files.exists(path)) {
                return path;
            }
        }
    }

    private static void save(Path path, ImageBuffer bottomUp)
        throws IOException {
        ImageBuffer image = flipRows(bottomUp);
        try (var channel = FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            ImageWriter.writePng(image, channel);
        }
    }

    /** OpenGL reads rows from the bottom up; PNG stores them from the top down. */
    private static ImageBuffer flipRows(ImageBuffer image) {
        int height = image.getHeight();
        var flipped = ImageBuffer.create(image.getWidth(), height, image.getFormat());
        for (int y = 0; y < height; y++) {
            flipped.getRowSlice(y).put(image.getRowSlice(height - 1 - y));
        }
        return flipped;
    }
}
