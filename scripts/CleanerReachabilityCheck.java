import org.lwjgl.system.MemoryUtil;

import java.lang.ref.Cleaner;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/**
 * Checks that views of a buffer LWJGL made from a raw address (as stb_image's results are) keep that
 * buffer reachable, so a Cleaner registered on it does not free memory a view still uses. ImageLoader
 * relies on this: it registers stb's buffer, and ImageBuffer hands out slices and asIntBuffer views,
 * and keeps only a read-only view once frozen.
 * <p>
 * Usage: java -cp <lwjgl jars> scripts/CleanerReachabilityCheck.java
 */
public class CleanerReachabilityCheck {

    static final Cleaner CLEANER = Cleaner.create();

    public static void main(String[] args)
        throws InterruptedException {
        check("slice", b -> b.slice(16, 32));
        check("slice of slice", b -> b.slice(16, 64).slice(8, 8));
        check("asIntBuffer", ByteBuffer::asIntBuffer);
        check("order + asIntBuffer", b -> b.order(ByteOrder.nativeOrder()).asIntBuffer());
        check("duplicate", ByteBuffer::duplicate);
        check("asReadOnlyBuffer", ByteBuffer::asReadOnlyBuffer);
    }

    static void check(String name, Function<ByteBuffer, Object> makeView)
        throws InterruptedException {
        var cleaned = new AtomicBoolean();
        Object view = makeView.apply(register(cleaned));

        collect();
        if (cleaned.get()) {
            throw new AssertionError(name + ": cleaned while the view was still reachable");
        }
        System.out.println("ok  " + name + ": kept while the view is reachable (" + view.getClass().getSimpleName() + ")");

        view = null;
        for (int i = 0; i < 50 && !cleaned.get(); i++) {
            collect();
        }
        if (!cleaned.get()) {
            throw new AssertionError(name + ": not cleaned after the view became unreachable");
        }
        System.out.println("ok  " + name + ": cleaned once the view is unreachable");
    }

    // In its own method, so no local in main keeps the original buffer alive.
    static ByteBuffer register(AtomicBoolean cleaned) {
        long address = MemoryUtil.nmemAlloc(256);
        ByteBuffer buffer = MemoryUtil.memByteBuffer(address, 256);
        CLEANER.register(buffer, () -> {
            MemoryUtil.nmemFree(address);
            cleaned.set(true);
        });
        return buffer;
    }

    static void collect()
        throws InterruptedException {
        System.gc();
        Thread.sleep(20);
    }
}
