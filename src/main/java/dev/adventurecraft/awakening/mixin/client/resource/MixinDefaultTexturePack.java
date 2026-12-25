package dev.adventurecraft.awakening.mixin.client.resource;

import dev.adventurecraft.awakening.extension.client.ExTextureManager;
import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.ImageLoadOptions;
import dev.adventurecraft.awakening.image.ImageLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.skins.DefaultTexturePack;
import net.minecraft.client.skins.TexturePack;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.awt.image.BufferedImage;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URL;

@Mixin(DefaultTexturePack.class)
public abstract class MixinDefaultTexturePack extends TexturePack {

    @Shadow private int texture;

    /** The game's /pack.png, in place of vanilla's BufferedImage icon. */
    @Unique private ImageBuffer iconImage;

    @Redirect(method = "<init>", at = @At(
        value = "INVOKE",
        target = "Ljavax/imageio/ImageIO;read(Ljava/net/URL;)Ljava/awt/image/BufferedImage;",
        remap = false))
    private BufferedImage readIcon(URL url)
        throws IOException {
        // Vanilla catches the IOException and prints it.
        if (url == null) {
            throw new FileNotFoundException("/pack.png");
        }
        this.iconImage = ImageLoader.load(url, ImageLoadOptions.withFormat(ImageFormat.RGBA_U8));
        return null;
    }

    @Overwrite
    public void unload(Minecraft minecraft) {
        if (this.iconImage != null) {
            minecraft.textures.releaseTexture(this.texture);
        }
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
