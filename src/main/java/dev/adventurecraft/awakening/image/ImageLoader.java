package dev.adventurecraft.awakening.image;

import dev.adventurecraft.awakening.layout.Size;
import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBIIOCallbacks;
import org.lwjgl.stb.STBIReadCallback;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.jni.JNINativeInterface;

import javax.annotation.WillNotClose;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.Cleaner;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.SeekableByteChannel;

public class ImageLoader {

    // Frees stb's pixel buffers once nothing refers to them any more.
    private static final Cleaner CLEANER = Cleaner.create();

    // Created once: each callback becomes a native upcall stub that is never freed, and the
    // lambdas capture nothing (every load passes its ChannelContext as the user pointer).
    private static final STBIIOCallbacks CALLBACKS = STBIIOCallbacks.create().set(
        (user, data, size) -> {
            ChannelContext ctx = MemoryUtil.memGlobalRefToObject(user);
            if (ctx.eof) {
                return 0;
            }
            try {
                int n = ctx.channel.read(STBIReadCallback.getData(data, size));
                if (n >= 0) {
                    return n;
                }
            } catch (IOException e) {
                ctx.ioe = e;
            }
            ctx.eof = true;
            return 0;
        },
        (user, size) -> {
            ChannelContext ctx = MemoryUtil.memGlobalRefToObject(user);
            if (ctx.eof) {
                return;
            }
            try (var stack = MemoryStack.stackPush()) {
                if (ctx.channel instanceof SeekableByteChannel seekable) {
                    seekable.position(seekable.position() + size);
                    return;
                }

                ByteBuffer buffer = stack.malloc(1024);
                while (size > 0) {
                    int toSkip = Math.min(size, buffer.capacity());
                    int n = ctx.channel.read(buffer.slice(0, toSkip));
                    if (n <= 0) {
                        if (n < 0) {
                            ctx.eof = true;
                        }
                        break;
                    }
                    size -= n;
                }
            } catch (IOException e) {
                ctx.ioe = e;
                ctx.eof = true;
            }
        },
        (user) -> {
            ChannelContext ctx = MemoryUtil.memGlobalRefToObject(user);
            return ctx.eof ? 1 : 0;
        });

    /**
     * Decodes an image. The channel is left open: closing it is up to the caller.
     *
     * @throws IOException if reading from channel fails, or the data cannot be decoded.
     */
    public static ImageBuffer load(@WillNotClose ReadableByteChannel channel, ImageLoadOptions options)
        throws IOException {
        var metaBuffer = BufferUtils.createIntBuffer(3);
        var context = new ChannelContext(channel);
        var user = JNINativeInterface.NewGlobalRef(context);
        try {
            int targetChannels = options.getTargetChannelCount();
            int targetBitDepth = options.getTargetBitDepth();

            var pixelBuffer = STBImage.stbi_load_from_callbacks(
                CALLBACKS,
                user,
                metaBuffer.slice(0, 1),
                metaBuffer.slice(1, 1),
                metaBuffer.slice(2, 1),
                targetChannels);
            if (context.ioe != null) {
                // stb may decode a partial image from data cut short by a read error.
                if (pixelBuffer != null) {
                    STBImage.stbi_image_free(pixelBuffer);
                }
                throw context.ioe;
            }
            if (pixelBuffer == null) {
                throw new IOException("Failed to decode image: " + STBImage.stbi_failure_reason());
            }
            // The ImageBuffer uses stb's memory as is, and frees it when closed. Otherwise, views of a
            // direct buffer (slice, asIntBuffer) keep it reachable, so register on stb's buffer
            // itself, not on the ImageBuffer.
            long pixelAddress = MemoryUtil.memAddress(pixelBuffer);
            Cleaner.Cleanable cleanable = CLEANER.register(pixelBuffer, () -> STBImage.nstbi_image_free(pixelAddress));
            try {
                return fromMeta(metaBuffer, pixelBuffer, targetChannels, targetBitDepth, cleanable);
            }
            catch (RuntimeException ex) {
                cleanable.clean();
                throw ex;
            }
        } finally {
            JNINativeInterface.DeleteGlobalRef(user);
        }
    }

    public static ImageBuffer load(URL url, ImageLoadOptions options)
        throws IOException {
        try (var stream = url.openStream()) {
            return load(stream, options);
        }
    }

    public static ImageBuffer load(@WillNotClose InputStream stream, ImageLoadOptions options)
        throws IOException {
        return load(Channels.newChannel(stream), options);
    }

    public static ImageBuffer load(File file, ImageLoadOptions options)
        throws IOException {
        try (var stream = new FileInputStream(file)) {
            return load(stream.getChannel(), options);
        }
    }

    /** Reads only the header of an image. The format is what {@link #load} makes of it, so palettes count as colors. */
    public static ImageInfo loadInfo(File file) throws IOException {
        try (var stream = new FileInputStream(file); var stack = MemoryStack.stackPush()) {
            var context = new ChannelContext(stream.getChannel());
            var width = stack.mallocInt(1);
            var height = stack.mallocInt(1);
            var channels = stack.mallocInt(1);
            var user = JNINativeInterface.NewGlobalRef(context);
            try {
                boolean isImage = STBImage.stbi_info_from_callbacks(CALLBACKS, user, width, height, channels);
                if (context.ioe != null) {
                    throw context.ioe;
                }
                if (!isImage) {
                    throw new IOException("Failed to read image: " + STBImage.stbi_failure_reason());
                }

                stream.getChannel().position(0);
                context.eof = false;
                int bitDepth = STBImage.stbi_is_16_bit_from_callbacks(CALLBACKS, user) ? 16 : 8;
                if (context.ioe != null) {
                    throw context.ioe;
                }
                var size = new Size(width.get(0), height.get(0));
                return new ImageInfo(size, ImageFormat.fromStb(channels.get(0), bitDepth));
            } finally {
                JNINativeInterface.DeleteGlobalRef(user);
            }
        }
    }

    private static ImageBuffer fromMeta(
        IntBuffer metaData, ByteBuffer pixelData, int desiredChannels, int bitDepth, Cleaner.Cleanable owner) {
        int width = metaData.get(0);
        int height = metaData.get(1);
        int channels = desiredChannels != 0 ? desiredChannels : metaData.get(2);

        var format = ImageFormat.fromStb(channels, bitDepth);
        if (format == null) {
            throw new RuntimeException("Unsupported image format.");
        }

        int stride = format.getByteStride(width);
        // The last row only needs room for its pixels, as in ImageBuffer.
        int size = height == 0 ? 0 : (stride * (height - 1) + format.getByteStride(width));
        if (pixelData.limit() < size) {
            throw new RuntimeException("Unexpected pixel buffer size.");
        }

        return new ImageBuffer(pixelData, width, height, stride, format, owner);
    }

    static class ChannelContext {
        final ReadableByteChannel channel;
        boolean eof = false;
        IOException ioe = null;

        ChannelContext(ReadableByteChannel channel) {
            this.channel = channel;
        }
    }
}
