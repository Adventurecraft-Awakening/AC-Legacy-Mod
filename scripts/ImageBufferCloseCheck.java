import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.ImageLoadOptions;
import dev.adventurecraft.awakening.image.ImageLoader;
import dev.adventurecraft.awakening.layout.IntRect;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Checks ImageBuffer.close: an image from ImageLoader empties its buffer and frees it (twice is
 * fine), and closing images that own no memory (create, wrap, slice) leaves them usable. A frozen
 * image rejects writes and stays readable after close.
 * <p>
 * Usage: java -cp <mod classes>:<lwjgl jars> scripts/ImageBufferCloseCheck.java <png>
 */
public class ImageBufferCloseCheck {

    public static void main(String[] args)
        throws Exception {
        byte[] bytes = Files.readAllBytes(Path.of(args[0]));
        var options = ImageLoadOptions.withFormat(ImageFormat.RGBA_U8);

        var loaded = ImageLoader.load(new java.io.ByteArrayInputStream(bytes), options);
        int size = loaded.getBuffer().remaining();
        var slice = loaded.slice(new IntRect(1, 1, 4, 4));
        slice.close();
        expect(loaded.getBuffer().remaining() == size, "closing a slice must not free its parent");
        loaded.close();
        expect(loaded.getBuffer().remaining() == 0, "a closed loaded image must have an empty buffer");
        expectThrows(() -> loaded.getRowSlice(0), "getRowSlice on a closed image");
        loaded.close();
        System.out.println("ok  loaded image: emptied on close, " + size + " bytes before; second close is fine");

        var created = ImageBuffer.create(8, 8, ImageFormat.RGBA_U8);
        created.close();
        expect(created.getBuffer().remaining() == 8 * 8 * 4, "create() must stay usable after close");
        created.getRowSlice(7);
        var wrapped = ImageBuffer.wrap(ByteBuffer.allocateDirect(64), 4, 4, ImageFormat.RGBA_U8);
        wrapped.close();
        expect(wrapped.getBuffer().remaining() == 64, "wrap() must stay usable after close");
        System.out.println("ok  create, wrap and slice: close does nothing");

        var frozen = ImageLoader.load(new java.io.ByteArrayInputStream(bytes), options);
        int[] before = frozen.getRgb(frozen.getBounds(), new int[size / 4], 0, frozen.getWidth());
        expect(frozen.freeze() == frozen && frozen.freeze() == frozen, "freeze must return the image");
        frozen.close();
        int[] after = frozen.getRgb(frozen.getBounds(), new int[size / 4], 0, frozen.getWidth());
        expect(java.util.Arrays.equals(before, after), "a frozen image must keep its pixels after close");
        expectThrows(() -> frozen.getBuffer().put(0, (byte) 1), "writing a frozen image");
        expectThrows(() -> frozen.getRowSlice(0).asIntBuffer().put(0, 1), "writing a frozen image's row");
        expectThrows(() -> frozen.slice(new IntRect(0, 0, 1, 1)).getBuffer().put(0, (byte) 1), "writing a frozen image's slice");
        expectThrows(loaded::freeze, "freezing a closed image");
        System.out.println("ok  frozen image: close does nothing");
    }

    static void expect(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    static void expectThrows(Runnable action, String what) {
        try {
            action.run();
        }
        catch (RuntimeException ex) {
            System.out.println("ok  " + what + " throws " + ex.getClass().getSimpleName());
            return;
        }
        throw new AssertionError(what + " did not throw");
    }
}
