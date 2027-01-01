package dev.adventurecraft.awakening.extension.client;

import dev.adventurecraft.awakening.common.AC_TextureAnimated;

import java.io.IOException;
import java.util.stream.Stream;

import dev.adventurecraft.awakening.image.ImageBuffer;
import net.minecraft.client.renderer.ptexture.DynamicTexture;

public interface ExTextureManager {

    <T extends DynamicTexture> Stream<T> getTextureBinders(Class<T> type);

    ImageBuffer getTextureImage(String name) throws IOException;

    void loadTexture(ImageBuffer image, int texId);

    void loadTexture(int id, String name);

    int loadTexture(ImageBuffer image);

    /**
     * Uploads the image to a new texture, like {@link #loadTexture(ImageBuffer)}, and keeps the
     * image so {@code reloadAll} uploads it again, like vanilla's {@code getTexture(BufferedImage)}:
     * mipmaps and anaglyph colors are made on upload, so changing those options needs the pixels.
     * The image is {@linkplain ImageBuffer#freeze frozen}.
     */
    int registerTexture(ImageBuffer image);

    void releaseTexture(int id);

    void clearTextureAnimations();

    void registerTextureAnimation(String animationName, AC_TextureAnimated animation);

    void unregisterTextureAnimation(String animationName);

    void replaceTexture(String keyName, String replacementName);

    /** How much of the tiles for 3D grass is always empty at the top, from 0 to 1. */
    float getGrassTop();

    void revertTextures();
}
