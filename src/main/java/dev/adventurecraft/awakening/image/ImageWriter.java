package dev.adventurecraft.awakening.image;

import org.lwjgl.stb.STBIWriteCallback;
import org.lwjgl.stb.STBImageWrite;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.jni.JNINativeInterface;

import javax.annotation.WillNotClose;
import java.io.IOException;
import java.lang.ref.Reference;
import java.nio.ByteBuffer;
import java.nio.channels.WritableByteChannel;

public final class ImageWriter {

    // TODO: compress with the JVM's zlib (java.util.zip.Deflater), for better compression and
    //  speed than stb's built-in compressor, and to take the compression level per call instead
    //  of from stb's global stbi_write_png_compression_level. stb_image_write has a hook for this,
    //  STBIW_ZLIB_COMPRESS, but LWJGL 3.4.3's STBImageWrite.stbi_zlib_compress is not a settable
    //  function pointer: its first 8 bytes on macOS arm64 decode as stb's own compressor prologue
    //  (sub sp, sp, #0xb0; stp x28, x27, [sp, #0x50]), so it points at the function's code and
    //  writing a callback there would write into read-only code. Fix the binding upstream.

    // Created once: a callback becomes a native upcall stub that is never freed, and the lambda
    // captures nothing (every write passes its ChannelContext as the user pointer).
    // stb calls back with chunks of the encoded file; an exception cannot cross native,
    // so keep the first one and skip the remaining chunks.
    private static final STBIWriteCallback CALLBACK = STBIWriteCallback.create((user, data, size) -> {
        ChannelContext context = MemoryUtil.memGlobalRefToObject(user);
        if (context.ioe != null) {
            return;
        }
        ByteBuffer chunk = STBIWriteCallback.getData(data, size);
        try {
            while (chunk.hasRemaining()) {
                context.channel.write(chunk);
            }
        }
        catch (IOException ex) {
            context.ioe = ex;
        }
    });

    private ImageWriter() {
    }

    /** Encodes an image as PNG, with its first row at the top. */
    public static void writePng(ImageBuffer image, @WillNotClose WritableByteChannel channel)
        throws IOException {
        writePng(image, channel, false);
    }

    /**
     * Encodes an image as PNG with stb_image_write.
     *
     * @param bottomUp the image's first row is the bottom one, as OpenGL reads pixels.
     * @throws IllegalArgumentException given {@link ImageFormat} is not supported, or the image's
     *                                  buffer is not direct.
     * @throws IOException if writing to channel fails, or the image cannot be encoded.
     */
    public static void writePng(ImageBuffer image, @WillNotClose WritableByteChannel channel, boolean bottomUp)
        throws IOException {
        ImageFormat format = image.getFormat();
        int components;
        if (format == ImageFormat.RGB_U8) {
            components = 3;
        }
        else if (format == ImageFormat.RGBA_U8) {
            components = 4;
        }
        else {
            throw new IllegalArgumentException("Cannot write " + format.toShortString() + " as PNG.");
        }

        // stb reads only the pixels of each row, which ImageBuffer guarantees are in its buffer.
        // The checked binding wants a full stride for the last row as well, which a slice lacks.
        ByteBuffer pixels = image.getBuffer();
        if (!pixels.isDirect()) {
            throw new IllegalArgumentException("Cannot write an image whose buffer is not direct.");
        }

        long firstRow = MemoryUtil.memAddress(pixels);
        int stride = image.getByteStride();
        if (bottomUp) {
            // Start at the last row and step back. stbi_flip_vertically_on_write does the same, but
            // is one flag for the whole process, so it would affect writes on other threads.
            firstRow += (long) stride * (image.getHeight() - 1);
            stride = -stride;
        }

        var context = new ChannelContext(channel);
        long user = JNINativeInterface.NewGlobalRef(context);
        try {
            boolean encoded = STBImageWrite.nstbi_write_png_to_func(
                CALLBACK.address(),
                user,
                image.getWidth(),
                image.getHeight(),
                components,
                firstRow,
                stride
            ) != 0;
            if (context.ioe != null || !encoded) {
                throw new IOException("stb_image_write failed to encode the PNG.", context.ioe);
            }
        }
        finally {
            JNINativeInterface.DeleteGlobalRef(user);
            // stb reads the pixels through a raw address: keep their buffer from being freed meanwhile.
            Reference.reachabilityFence(pixels);
        }
    }

    private static final class ChannelContext {
        final WritableByteChannel channel;
        IOException ioe = null;

        ChannelContext(WritableByteChannel channel) {
            this.channel = channel;
        }
    }
}
