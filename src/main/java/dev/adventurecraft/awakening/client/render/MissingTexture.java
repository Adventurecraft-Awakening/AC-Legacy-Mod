package dev.adventurecraft.awakening.client.render;

import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.Rgba;

import java.nio.IntBuffer;

/**
 * The image shown for a texture that cannot be loaded, in place of vanilla's missingTex:
 * a magenta and black checkerboard, as in later Minecraft versions.
 * <p>
 * It lives outside MixinTextureManager because a static field initialiser in that mixin
 * made Mixin drop the mixin's instance field initialisers from the Textures constructor.
 */
public final class MissingTexture {

    public static final ImageBuffer IMAGE = create().freeze();

    private MissingTexture() {
    }

    private static ImageBuffer create() {
        int size = 16;
        var image = ImageBuffer.create(size, size, ImageFormat.RGBA_U8);
        int magenta = Rgba.fromRgba8(248, 0, 248, 255);
        int black = Rgba.fromRgba8(0, 0, 0, 255);
        for (int y = 0; y < size; y++) {
            IntBuffer row = image.getRowSlice(y).asIntBuffer();
            for (int x = 0; x < size; x++) {
                row.put(x, (x < size / 2) == (y < size / 2) ? magenta : black);
            }
        }
        return image;
    }
}
