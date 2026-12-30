package dev.adventurecraft.awakening.util;

import org.lwjgl.util.zstd.Zstd;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;

import static org.lwjgl.system.MemoryUtil.memAlloc;
import static org.lwjgl.system.MemoryUtil.memFree;

public final class ZstdUtil {

    private ZstdUtil() {
    }

    /** Collects what is written, and compresses it into {@code out} when closed, which also closes {@code out}. */
    public static OutputStream compressTo(OutputStream out, int level) {
        return new ByteArrayOutputStream() {
            @Override
            public void close() throws IOException {
                out.write(compress(this.buf, this.count, level));
                out.close();
            }
        };
    }

    private static byte[] compress(byte[] data, int length, int level) throws IOException {
        long context = Zstd.ZSTD_createCCtx();
        ByteBuffer src = memAlloc(length);
        ByteBuffer dst = memAlloc((int) Zstd.ZSTD_compressBound(length));
        try {
            check(Zstd.ZSTD_CCtx_setParameter(context, Zstd.ZSTD_c_compressionLevel, level));
            // Finds damaged data, as zlib's checksum does.
            check(Zstd.ZSTD_CCtx_setParameter(context, Zstd.ZSTD_c_checksumFlag, 1));
            src.put(data, 0, length).flip();
            byte[] result = new byte[(int) check(Zstd.ZSTD_compress2(context, dst, src))];
            dst.get(result);
            return result;
        }
        finally {
            memFree(dst);
            memFree(src);
            Zstd.ZSTD_freeCCtx(context);
        }
    }

    public static byte[] decompress(byte[] frame) throws IOException {
        ByteBuffer src = memAlloc(frame.length);
        ByteBuffer dst = null;
        try {
            src.put(frame).flip();
            long size = Zstd.ZSTD_getFrameContentSize(src);
            // Negative if the frame is damaged.
            if (size < 0 || size > Integer.MAX_VALUE) {
                throw new IOException("Damaged Zstandard frame");
            }
            dst = memAlloc((int) size);
            byte[] result = new byte[(int) check(Zstd.ZSTD_decompress(dst, src))];
            dst.get(result);
            return result;
        }
        finally {
            memFree(dst);
            memFree(src);
        }
    }

    private static long check(long result) throws IOException {
        if (Zstd.ZSTD_isError(result)) {
            throw new IOException("Zstandard: " + Zstd.ZSTD_getErrorName(result));
        }
        return result;
    }
}
