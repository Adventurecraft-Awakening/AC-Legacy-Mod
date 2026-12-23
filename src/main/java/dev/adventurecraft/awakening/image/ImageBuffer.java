package dev.adventurecraft.awakening.image;

import dev.adventurecraft.awakening.layout.IntPoint;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.layout.Size;
import org.apache.commons.lang3.NotImplementedException;
import org.lwjgl.BufferUtils;

import javax.annotation.Nullable;
import java.lang.ref.Cleaner;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

/**
 * An image's pixels in a buffer, row by row with a byte stride.
 * <p>
 * An image may own native memory (see {@link ImageLoader}).
 * Whoever keeps an image it was handed should {@link #freeze} it.
 */
public final class ImageBuffer implements AutoCloseable {

    private static final ByteBuffer CLOSED = BufferUtils.createByteBuffer(0);

    private ByteBuffer buffer;
    private boolean frozen;
    private final @Nullable Cleaner.Cleanable owner;
    private final int width;
    private final int height;
    private final int stride;
    private final ImageFormat format;

    ImageBuffer(ByteBuffer buffer, int width, int height, int stride, ImageFormat format) {
        this(buffer, width, height, stride, format, null);
    }

    /**
     * @param owner frees the buffer's memory, if this image owns it.
     */
    ImageBuffer(
        ByteBuffer buffer, int width, int height, int stride, ImageFormat format, @Nullable Cleaner.Cleanable owner) {
        if (format == null) {
            throw new IllegalArgumentException("'format' is null.");
        }

        int minStride = format.getByteStride(width);
        if (stride < minStride) {
            throw new IllegalArgumentException(String.format("'stride' (%d) is less than minimum stride (%d) for width (%d).",
                stride,
                minStride,
                width
            ));
        }

        // The last row only needs room for its pixels, so a view of a region (see slice) fits.
        final int size = height == 0 ? 0 : stride * (height - 1) + minStride;
        if (buffer.remaining() < size) {
            throw new IllegalArgumentException(String.format(
                "'buffer' size (%d) is less than bounds (%d * (%d - 1) + %d = %d).",
                buffer.remaining(),
                stride,
                height,
                minStride,
                size
            ));
        }

        this.buffer = buffer;
        this.owner = owner;
        this.width = width;
        this.height = height;
        this.stride = stride;
        this.format = format;
    }

    public IntRect getBounds() {
        return new IntRect(0, 0, this.width, this.height);
    }

    public Size getSize() {
        return new Size(this.width, this.height);
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    public int getByteStride() {
        return this.stride;
    }

    public ImageFormat getFormat() {
        return this.format;
    }

    public ByteBuffer getBuffer() {
        return this.buffer;
    }

    /** The pixels of one row, without the padding up to the stride. */
    public ByteBuffer getRowSlice(int y) {
        int rowSize = this.format.getByteStride(this.width);
        return this.buffer.slice(y * this.stride, rowSize).order(ByteOrder.nativeOrder());
    }

    /**
     * A view of a region of this image, sharing its buffer and stride.
     */
    public ImageBuffer slice(IntRect rect) {
        if (!this.getBounds().contains(rect)) {
            throw new IndexOutOfBoundsException(String.format(
                "Region (%d, %d, %d, %d) is outside the image (%d x %d).",
                rect.x, rect.y, rect.w, rect.h, this.width, this.height
            ));
        }
        int start = rect.y * this.stride + this.format.getByteStride(rect.x);
        int size = rect.h == 0 ? 0 : this.stride * (rect.h - 1) + this.format.getByteStride(rect.w);
        return new ImageBuffer(this.buffer.slice(start, size), rect.w, rect.h, this.stride, this.format);
    }

    /**
     * Makes this image read-only for good: its buffer, and views taken from it from now on, throw on
     * writes, and {@link #close} does nothing. Memory it owns is freed once the image and all its
     * views are unreachable. Views taken before can still write.
     *
     * @return this image.
     * @throws IllegalStateException if the image was closed.
     */
    public ImageBuffer freeze() {
        if (this.buffer == CLOSED) {
            throw new IllegalStateException("The image is closed.");
        }
        if (!this.frozen) {
            // The view keeps the original buffer reachable, which ImageLoader's Cleaner watches.
            this.buffer = this.buffer.asReadOnlyBuffer().order(this.buffer.order());
            this.frozen = true;
        }
        return this;
    }

    /**
     * Frees the memory this image owns, if any; images from {@link #create}, {@link #wrap} and
     * {@link #slice} own none, and closing them or a frozen image does nothing. After that, this image's buffer is
     * empty, so using it fails, but slices and views taken from it before point at freed memory and
     * must not be used either. Not safe to call while another thread uses the image.
     */
    @Override
    public void close() {
        if (this.owner != null && !this.frozen) {
            this.buffer = CLOSED;
            this.owner.clean();
        }
    }

    public void copyTo(ImageBuffer dst, IntPoint dstPoint, IntPoint srcPoint, Size size) {
        var src = this;

        int srcStart = src.format.getByteStride(srcPoint.x);
        int dstStart = dst.format.getByteStride(dstPoint.x);
        int srcSize = src.format.getByteStride(size.w);
        int dstSize = dst.format.getByteStride(size.w);

        if (src.format == dst.format) {
            for (int y = 0; y < size.h; y++) {
                var srcSpan = src.getRowSlice(y + srcPoint.y).slice(srcStart, srcSize);
                var dstSpan = dst.getRowSlice(y + dstPoint.y).slice(dstStart, dstSize);
                dstSpan.put(srcSpan);
            }
        }
        else {
            var srcBuffer = BufferUtils.createByteBuffer(src.format.getByteStride(size.w));
            var dstBuffer = BufferUtils.createByteBuffer(dst.format.getByteStride(size.w));
            throw new NotImplementedException();
        }
    }

    public void copyTo(ImageBuffer dst) {
        copyTo(dst, IntPoint.zero, IntPoint.zero, this.getSize());
    }

    public void copyTo(IntBuffer dst, IntPoint dstPoint, IntPoint srcPoint, Size size, ImageFormat dstFormat) {
        var src = this;
        if (src.format == dstFormat) {
            blitTo(dst, dstPoint, srcPoint, size);
            return;
        }

        if (src.format == ImageFormat.RGBA_U8) {
            if (dstFormat == ImageFormat.BGRA_U8) {
                swapRedAndBlue(dst, dstPoint, srcPoint, size);
                return;
            }
        }

        if (src.format == ImageFormat.BGRA_U8) {
            if (dstFormat == ImageFormat.RGBA_U8) {
                swapRedAndBlue(dst, dstPoint, srcPoint, size);
                return;
            }
        }

        throw new NotImplementedException(String.format(
            "Cannot convert source (%s) to destination (%s).",
            src.format.toShortString(),
            dstFormat.toShortString()
        ));
    }

    private void blitTo(IntBuffer dst, IntPoint dstPoint, IntPoint srcPoint, Size size) {
        var src = this;
        int dstOffset = dstPoint.y * size.w + dstPoint.x;
        for (int i = 0; i < size.h; i++) {
            var srcSpan = src.getRowSlice(i + srcPoint.y).asIntBuffer().slice(srcPoint.x, size.w);
            var dstSpan = dst.slice(dstOffset, size.w);

            dstSpan.put(srcSpan);
            dstOffset += size.w;
        }
    }

    private void swapRedAndBlue(IntBuffer dst, IntPoint dstPoint, IntPoint srcPoint, Size size) {
        var src = this;
        int dstOffset = dstPoint.y * size.w + dstPoint.x;
        for (int i = 0; i < size.h; i++) {
            var srcSpan = src.getRowSlice(i + srcPoint.y).asIntBuffer().slice(srcPoint.x, size.w);
            var dstSpan = dst.slice(dstOffset, size.w);

            for (int j = 0; j < size.w; j++) {
                dstSpan.put(j, Rgba.fromBgra(srcSpan.get(j)));
            }
            dstOffset += size.w;
        }
    }

    public void copyTo(IntBuffer dst, ImageFormat format) {
        this.copyTo(dst, IntPoint.zero, IntPoint.zero, this.getSize(), format);
    }

    /**
     * Copies a region as ARGB, in place of {@code BufferedImage.getRGB} in vanilla code.
     *
     * @param offset must be 0: vanilla always reads into the start of the array.
     * @param scan   must be the region's width: vanilla always reads whole rows.
     * @return the given array.
     */
    public int[] getRgb(IntRect rect, int[] pixels, int offset, int scan) {
        if (offset != 0 || scan != rect.w) {
            throw new IllegalArgumentException(String.format(
                "Cannot read with offset %d and scan %d for width %d.", offset, scan, rect.w));
        }
        this.slice(rect).copyTo(IntBuffer.wrap(pixels), ImageFormat.BGRA_U8);
        return pixels;
    }

    public static ImageBuffer create(int width, int height, int stride, ImageFormat format) {
        int capacity = stride * height;
        var buffer = BufferUtils.createByteBuffer(capacity).limit(capacity);
        return new ImageBuffer(buffer, width, height, stride, format);
    }

    public static ImageBuffer create(int width, int height, ImageFormat format) {
        int stride = format.getByteStride(width);
        return create(width, height, stride, format);
    }

    public static ImageBuffer wrap(ByteBuffer buffer, int width, int height, int stride, ImageFormat format) {
        return new ImageBuffer(buffer, width, height, stride, format);
    }

    public static ImageBuffer wrap(ByteBuffer buffer, int width, int height, ImageFormat format) {
        int stride = format.getByteStride(width);
        return wrap(buffer, width, height, stride, format);
    }
}
