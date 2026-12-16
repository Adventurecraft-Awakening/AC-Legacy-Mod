import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBIEOFCallbackI;
import org.lwjgl.stb.STBIIOCallbacks;
import org.lwjgl.stb.STBIReadCallback;
import org.lwjgl.stb.STBIReadCallbackI;
import org.lwjgl.stb.STBISkipCallbackI;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.jni.JNINativeInterface;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Compares the ways ImageLoader and ImageWriter hand state to stb callbacks:
 * <ul>
 * <li>a new callback (upcall stub) per call, freed after it (ImageWriter before it shared one callback);</li>
 * <li>shared callbacks with a JNI global ref as the user pointer (ImageLoader);</li>
 * <li>shared callbacks reading a ThreadLocal.</li>
 * </ul>
 * Times each cost on its own, and counts the read callbacks stb makes for one image, to turn
 * the per-callback costs into a per-load cost.
 * <p>
 * Usage: java -cp <lwjgl and lwjgl-stb jars and natives> scripts/CallbackContextBench.java <png>
 */
public class CallbackContextBench {

    static long sink;

    public static void main(String[] args)
        throws Exception {
        byte[] png = Files.readAllBytes(Path.of(args[0]));
        System.out.printf("read callbacks per load of %s (%d bytes): %d%n",
            Path.of(args[0]).getFileName(), png.length, countReadCallbacks(png));

        STBIReadCallbackI read = (user, data, size) -> 0;
        Object context = new Object();
        long ref = JNINativeInterface.NewGlobalRef(context);
        ThreadLocal<Object> local = new ThreadLocal<>();

        int n = 200_000;
        for (int round = 0; round < 3; round++) {
            System.out.printf("round %d%n", round + 1);
            time("  create + free a callback stub", n / 10, () -> {
                var callback = STBIReadCallback.create(read);
                sink += callback.address();
                callback.free();
            });
            time("  NewGlobalRef + DeleteGlobalRef", n, () -> {
                long r = JNINativeInterface.NewGlobalRef(context);
                sink += r;
                JNINativeInterface.DeleteGlobalRef(r);
            });
            time("  memGlobalRefToObject", n, () -> {
                Object o = MemoryUtil.memGlobalRefToObject(ref);
                sink += o.hashCode();
            });
            time("  ThreadLocal set + remove", n, () -> {
                local.set(context);
                local.remove();
            });
            local.set(context);
            time("  ThreadLocal get", n, () -> sink += local.get().hashCode());
            local.remove();
        }
        JNINativeInterface.DeleteGlobalRef(ref);
        System.out.println("(sink " + (sink & 1) + ")");
    }

    private static void time(String label, int n, Runnable op) {
        long start = System.nanoTime();
        for (int i = 0; i < n; i++) {
            op.run();
        }
        double ns = (System.nanoTime() - start) / (double) n;
        System.out.printf("%-36s %10.1f ns/op%n", label, ns);
    }

    private static int countReadCallbacks(byte[] png) {
        ByteBuffer source = ByteBuffer.wrap(png);
        int[] calls = {0};
        STBIReadCallbackI read = (user, data, size) -> {
            calls[0]++;
            ByteBuffer dst = STBIReadCallback.getData(data, size);
            int n = Math.min(size, source.remaining());
            dst.put(dst.position(), source, source.position(), n);
            source.position(source.position() + n);
            return n;
        };
        STBISkipCallbackI skip = (user, n) -> source.position(source.position() + n);
        STBIEOFCallbackI eof = user -> source.hasRemaining() ? 0 : 1;
        try (var callbacks = STBIIOCallbacks.malloc()) {
            callbacks.set(read, skip, eof);
            var meta = BufferUtils.createIntBuffer(3);
            ByteBuffer pixels = STBImage.stbi_load_from_callbacks(
                callbacks, 0L, meta.slice(0, 1), meta.slice(1, 1), meta.slice(2, 1), 4);
            if (pixels == null) {
                throw new IllegalStateException("decode failed: " + STBImage.stbi_failure_reason());
            }
            STBImage.stbi_image_free(pixels);
            callbacks.read().free();
            callbacks.skip().free();
            callbacks.eof().free();
        }
        return calls[0];
    }
}
