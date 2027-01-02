package dev.adventurecraft.awakening.client;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.ImageResizer;
import dev.adventurecraft.awakening.image.ImageWriter;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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

    /** Of the picture in the folder of a save, as in newer versions of the game. */
    public static final String ICON_NAME = "icon.png";
    /** In pixels of the GUI, close to 16:9. */
    public static final int ICON_WIDTH = 57, ICON_HEIGHT = 32;
    private static final int ICON_SCALE = 4;

    private static final DateTimeFormatter NAME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss");

    // One thread, so saves run in order and two of them cannot pick the same file name.
    // The game waits for it on quit, see finish(). Only a killed process cuts a save short, and
    // since the PNG is written to a temporary file and moved into place when complete, that leaves
    // at most a "*.png.tmp" file, never a partial ".png".
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().name("Screenshot saver").daemon().factory());

    private ScreenshotSaver() {
    }

    /**
     * Reads the framebuffer and saves it as a PNG in {@code <gameDir>/screenshots}, named after
     * the current time as vanilla does. Call on the render thread; the file name is picked and
     * the file written on the saver thread, through a temporary file.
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
                return save(dir, name, image, false);
            }
            catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }, EXECUTOR);
    }

    /** Replaces the icon of a save with the middle of the framebuffer. Call on the render thread, as {@link #grab}. */
    public static void saveIcon(Path saveFolder, int width, int height) {
        int cutWidth = Math.min(width, height * ICON_WIDTH / ICON_HEIGHT);
        int cutHeight = Math.min(height, width * ICON_HEIGHT / ICON_WIDTH);
        var image = ImageBuffer.create(cutWidth, cutHeight, ImageFormat.RGBA_U8);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glReadPixels(
            (width - cutWidth) / 2, (height - cutHeight) / 2, cutWidth, cutHeight,
            GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, image.getBuffer());

        EXECUTOR.execute(() -> {
            var pixels = image.getBuffer();
            for (int i = 3; i < cutWidth * cutHeight * 4; i += 4) {
                pixels.put(i, (byte) 0xff); // The game leaves any alpha behind.
            }
            var icon = ImageBuffer.create(ICON_WIDTH * ICON_SCALE, ICON_HEIGHT * ICON_SCALE, ImageFormat.RGBA_U8);
            ImageResizer.resize(image, icon);

            try {
                save(saveFolder, "icon", icon, true);
            }
            catch (IOException ex) {
                ACMod.LOGGER.warn("Failed to save the icon of \"{}\".", saveFolder, ex);
            }
        });
    }

    /**
     * Waits until every save has finished or failed. Call when the game quits; no screenshots can
     * be taken afterwards.
     */
    public static void finish() {
        EXECUTOR.close();
    }

    /**
     * Writes the image to a {@code .tmp} file, then moves it to {@code <name>.png}, or if that exists
     * and isn't to be replaced, to the first free {@code <name>_2.png} and so on. A save killed halfway
     * leaves its {@code .tmp} file behind, which nothing reads and which is safe to delete.
     */
    private static Path save(Path dir, String name, ImageBuffer image, boolean replace)
        throws IOException {
        Files.createDirectories(dir);
        // CREATE_NEW and the process id keep two games from writing to the same file.
        Path temp = dir.resolve(name + "." + ProcessHandle.current().pid() + ".png.tmp");
        // Opened before the try, so a failure to create the file does not delete one we don't own.
        FileChannel channel = FileChannel.open(temp, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        try {
            try (channel) {
                // OpenGL reads rows from the bottom up.
                ImageWriter.writePng(image, channel, true);
            }
            return replace
                ? Files.move(temp, dir.resolve(name + ".png"), StandardCopyOption.REPLACE_EXISTING)
                : moveToFreeName(temp, dir, name);
        }
        catch (Throwable ex) {
            try {
                Files.deleteIfExists(temp);
            }
            catch (IOException deleteEx) {
                ex.addSuppressed(deleteEx);
            }
            throw ex;
        }
    }

    /**
     * Renames the finished file without ever replacing another. A plain move (not ATOMIC_MOVE)
     * is used on purpose: it throws if the target exists, where ATOMIC_MOVE may replace it on
     * POSIX. Within one directory it is still a single rename, so the target appears complete.
     */
    private static Path moveToFreeName(Path temp, Path dir, String name)
        throws IOException {
        for (int n = 1; ; n++) {
            Path path = dir.resolve(name + (n == 1 ? "" : "_" + n) + ".png");
            try {
                return Files.move(temp, path);
            }
            catch (FileAlreadyExistsException ex) {
                // Taken by an earlier screenshot or another process: try the next name.
            }
        }
    }
}
