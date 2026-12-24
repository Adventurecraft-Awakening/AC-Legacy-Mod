import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.ImageLoadOptions;
import dev.adventurecraft.awakening.image.ImageLoader;
import dev.adventurecraft.awakening.layout.IntRect;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.IntBuffer;
import java.util.zip.ZipFile;

/**
 * Checks that ImageLoader (stb_image) gives the same ARGB pixels as vanilla's ImageIO path
 * (BufferedImage.getRGB) for images inside a jar or zip.
 * <p>
 * Usage: java -cp <mod classes>:<lwjgl jars> scripts/CompareImageDecoders.java <jar> <entry>...
 * <p>
 * Exits with status 1 if any image differs or fails to decode.
 */
public class CompareImageDecoders {

    public static void main(String[] args)
        throws IOException {
        if (args.length < 2) {
            System.err.println("usage: CompareImageDecoders <jar> <entry>...");
            System.exit(2);
        }

        boolean allEqual = true;
        try (var zip = new ZipFile(args[0])) {
            for (int i = 1; i < args.length; i++) {
                String name = args[i];
                var entry = zip.getEntry(name);
                if (entry == null) {
                    throw new IOException("No entry \"" + name + "\" in " + args[0]);
                }
                byte[] bytes;
                try (var in = zip.getInputStream(entry)) {
                    bytes = in.readAllBytes();
                }
                allEqual &= compare(name, bytes);
            }
        }
        System.exit(allEqual ? 0 : 1);
    }

    private static boolean compare(String name, byte[] bytes)
        throws IOException {
        BufferedImage awt = ImageIO.read(new ByteArrayInputStream(bytes));
        if (awt == null) {
            System.out.printf("%s: ImageIO could not decode it%n", name);
            return false;
        }
        int w = awt.getWidth();
        int h = awt.getHeight();
        int[] expected = awt.getRGB(0, 0, w, h, null, 0, w);

        ImageBuffer stb;
        try {
            stb = ImageLoader.load(new ByteArrayInputStream(bytes), ImageLoadOptions.withFormat(ImageFormat.RGBA_U8));
        }
        catch (IOException ex) {
            System.out.printf("%s: ImageLoader could not decode it: %s%n", name, ex.getMessage());
            return false;
        }
        if (stb.getWidth() != w || stb.getHeight() != h) {
            System.out.printf("%s: size %dx%d vs %dx%d%n", name, w, h, stb.getWidth(), stb.getHeight());
            return false;
        }
        int[] actual = new int[w * h];
        stb.copyTo(IntBuffer.wrap(actual), ImageFormat.BGRA_U8);

        // ImageBuffer.slice stands in for getRGB on a region in vanilla code: check one off the origin,
        // touching the bottom-right corner, where the view's last row is shorter than its stride.
        int rx = w / 4, ry = h / 4, rw = w - rx, rh = h - ry;
        if (rw > 0 && rh > 0) {
            int[] awtRegion = awt.getRGB(rx, ry, rw, rh, null, 0, rw);
            int[] stbRegion = new int[rw * rh];
            stb.slice(new IntRect(rx, ry, rw, rh)).copyTo(IntBuffer.wrap(stbRegion), ImageFormat.BGRA_U8);
            if (!java.util.Arrays.equals(awtRegion, stbRegion)) {
                System.out.printf("%s: slice (%d, %d, %d, %d) differs from getRGB%n", name, rx, ry, rw, rh);
                return false;
            }
        }

        int diffs = 0;
        int first = -1;
        for (int i = 0; i < expected.length; i++) {
            if (expected[i] != actual[i]) {
                if (first < 0) {
                    first = i;
                }
                diffs++;
            }
        }
        if (diffs == 0) {
            System.out.printf("%s: %dx%d, all pixels equal (AWT type %d)%n", name, w, h, awt.getType());
            return true;
        }
        System.out.printf(
            "%s: %dx%d, %d pixels differ; first at (%d, %d): ImageIO %08x, ImageLoader %08x (AWT type %d)%n",
            name, w, h, diffs, first % w, first / w, expected[first], actual[first], awt.getType());
        return false;
    }
}
