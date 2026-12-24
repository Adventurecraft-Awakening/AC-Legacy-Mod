import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.ImageLoadOptions;
import dev.adventurecraft.awakening.image.ImageLoader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loads one image many times with ImageLoader and prints the process's resident memory, to show
 * whether loads leak native memory. The Java heap is collected before each reading, so what keeps
 * growing is native.
 * <p>
 * Usage: java -cp <mod classes>:<lwjgl jars> scripts/ImageLoaderLeakCheck.java <png> <loads> [close]
 * <p>
 * With "close", each image is closed right after loading instead of being left to the GC.
 */
public class ImageLoaderLeakCheck {

    public static void main(String[] args)
        throws IOException, InterruptedException {
        byte[] bytes = Files.readAllBytes(Path.of(args[0]));
        int loads = Integer.parseInt(args[1]);
        var options = ImageLoadOptions.withFormat(ImageFormat.RGBA_U8);
        boolean close = args.length > 2 && args[2].equals("close");

        printRss("before", 0);
        for (int i = 1; i <= loads; i++) {
            var image = ImageLoader.load(new ByteArrayInputStream(bytes), options);
            if (close) {
                image.close();
            }
            if (i % (loads / 4) == 0) {
                printRss("after", i);
            }
        }
    }

    private static void printRss(String label, int loads)
        throws IOException, InterruptedException {
        System.gc();
        Thread.sleep(200);
        long pid = ProcessHandle.current().pid();
        var ps = new ProcessBuilder("ps", "-o", "rss=", "-p", Long.toString(pid)).start();
        String rssKiB = new String(ps.getInputStream().readAllBytes()).trim();
        ps.waitFor();
        System.out.printf("%s %d loads: RSS %d MiB%n", label, loads, Long.parseLong(rssKiB) / 1024);
    }
}
