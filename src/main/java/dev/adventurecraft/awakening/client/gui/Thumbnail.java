package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.extension.client.ExTextureManager;
import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.ImageLoadOptions;
import dev.adventurecraft.awakening.image.ImageLoader;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.IntCorner;
import dev.adventurecraft.awakening.layout.Rect;
import dev.adventurecraft.awakening.util.DrawUtil;
import dev.adventurecraft.awakening.util.FutureUtil;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.client.renderer.Textures;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** An image file that loads in the background once it is drawn. */
public final class Thumbnail {

    private static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private final @Nullable File file;
    private final @Nullable String fallback;
    private Future<ImageBuffer> image;
    private int texture = -1;

    /** @param fallback the texture to draw if the file is missing or broken, or null to draw nothing */
    public Thumbnail(@Nullable File file, @Nullable String fallback) {
        this.file = file;
        this.fallback = fallback;
    }

    public void draw(Textures textures, int x, int y, int width, int height) {
        if (this.image == null) {
            this.image = EXECUTOR.submit(this::load);
        }
        if (!this.image.isDone()) {
            return;
        }

        int id = this.texture;
        if (id < 0) {
            ImageBuffer loaded = FutureUtil.getOrElse(this.image, null);
            if (loaded != null) {
                id = this.texture = ((ExTextureManager) textures).loadTexture(loaded);
            }
            else if (this.fallback != null) {
                id = textures.loadTexture(this.fallback);
            }
            else {
                return;
            }
        }

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        var ts = Tesselator.instance;
        ts.begin();
        DrawUtil.fillRect(ts, new Rect(x, y, width, height), new IntCorner(Rgba.WHITE), new Rect(0, 0, 1, 1));
        ts.end();
    }

    public void release(Textures textures) {
        if (this.texture >= 0) {
            textures.releaseTexture(this.texture);
            this.texture = -1;
        }
    }

    private @Nullable ImageBuffer load() {
        if (this.file == null || !this.file.exists()) {
            return null;
        }
        try {
            return ImageLoader.load(this.file, new ImageLoadOptions().withDesiredFormat(ImageFormat.RGBA_U8));
        }
        catch (IOException ex) {
            ACMod.LOGGER.warn("Failed to read thumbnail \"{}\".", this.file.getPath(), ex);
            return null;
        }
    }
}
