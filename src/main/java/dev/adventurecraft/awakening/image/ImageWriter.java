package dev.adventurecraft.awakening.image;

import org.lwjgl.stb.STBIWriteCallback;
import org.lwjgl.stb.STBImageWrite;

import javax.annotation.WillNotClose;
import java.io.IOException;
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

    private ImageWriter() {
    }

    /**
     * Encodes an image as PNG with stb_image_write. The channel is left open: closing it is up to
     * the caller.
     *
     * @throws IllegalArgumentException if the format is not {@link ImageFormat#RGB_U8} or
     *                                  {@link ImageFormat#RGBA_U8}.
     * @throws IOException              if writing to the channel fails.
     */
    public static void writePng(ImageBuffer image, @WillNotClose WritableByteChannel channel)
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

        var context = new ChannelContext(channel);
        // stb calls back with chunks of the encoded file; an exception cannot cross the native
        // call, so keep the first one and skip the remaining chunks.
        try (var callback = STBIWriteCallback.create((user, data, size) -> {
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
        })) {
            boolean encoded = STBImageWrite.stbi_write_png_to_func(
                callback,
                0L,
                image.getWidth(),
                image.getHeight(),
                components,
                image.getBuffer(),
                image.getByteStride());
            if (context.ioe != null || !encoded) {
                throw new IOException("stb_image_write failed to encode the PNG.", context.ioe);
            }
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
