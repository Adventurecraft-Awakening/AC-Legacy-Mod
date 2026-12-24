package dev.adventurecraft.awakening.mixin.client.resource;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.extension.client.ExTextureManager;
import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.ImageLoadOptions;
import dev.adventurecraft.awakening.image.ImageLoader;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.skins.FileTexturePack;
import net.minecraft.client.skins.TexturePack;

@Mixin(FileTexturePack.class)
public abstract class MixinZippedTexturePack extends TexturePack {

    @Shadow private int texture;
    @Shadow private File file;

    /** The pack's pack.png, in place of vanilla's BufferedImage icon. */
    @Unique private ImageBuffer iconImage;

    @Redirect(method = "getResource", at = @At(
        value = "INVOKE",
        target = "Ljava/lang/Class;getResourceAsStream(Ljava/lang/String;)Ljava/io/InputStream;",
        remap = false))
    private InputStream useGetResourceAsStreamFromSuper(Class<?> instance, String key) {
        return super.getResource(key);
    }

    @Redirect(method = "load", at = @At(
        value = "INVOKE",
        target = "Ljavax/imageio/ImageIO;read(Ljava/io/InputStream;)Ljava/awt/image/BufferedImage;",
        remap = false))
    private BufferedImage readIcon(InputStream stream) {
        String name = this.file.getName() + "/pack.png";
        try {
            // Vanilla closes the stream after this call.
            this.iconImage = ImageLoader.load(stream, ImageLoadOptions.withFormat(ImageFormat.RGBA_U8));
        }
        catch (IOException ex) {
            // Vanilla ignores every error here; say why the pack shows the unknown-pack icon.
            ACMod.LOGGER.warn("Failed to read texture pack icon \"{}\".", name, ex);
        }
        return null;
    }

    @Overwrite
    public void unload(Minecraft minecraft) {
        if (this.iconImage != null) {
            minecraft.textures.releaseTexture(this.texture);
        }
        this.deselect();
    }

    @Overwrite
    public void bindTexture(Minecraft minecraft) {
        if (this.iconImage != null && this.texture < 0) {
            this.texture = ((ExTextureManager) minecraft.textures).registerTexture(this.iconImage);
        }

        if (this.iconImage != null) {
            minecraft.textures.bind(this.texture);
        }
        else {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, minecraft.textures.loadTexture("/gui/unknown_pack.png"));
        }
    }
}
