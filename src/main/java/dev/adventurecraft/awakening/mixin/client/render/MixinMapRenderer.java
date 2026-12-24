package dev.adventurecraft.awakening.mixin.client.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.adventurecraft.awakening.extension.client.ExTextureManager;
import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.image.ImageFormat;
import net.minecraft.client.renderer.MapRenderer;
import net.minecraft.client.renderer.Textures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.awt.image.BufferedImage;

/**
 * The constructor makes the map's texture from a blank 128x128 BufferedImage. Make it from a
 * blank ImageBuffer instead; the map's pixels are uploaded into it later, as in vanilla.
 */
@Mixin(MapRenderer.class)
public abstract class MixinMapRenderer {

    // A @Redirect of NEW may not return null, so wrap it instead and never call the original.
    @WrapOperation(method = "<init>", at = @At(value = "NEW", target = "java/awt/image/BufferedImage", remap = false))
    private BufferedImage skipBlankImage(int width, int height, int type, Operation<BufferedImage> original) {
        return null;
    }

    @Redirect(method = "<init>", at = @At(
        value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/Textures;getTexture(Ljava/awt/image/BufferedImage;)I"))
    private int createBlankTexture(Textures textures, BufferedImage image) {
        return ((ExTextureManager) textures).registerTexture(ImageBuffer.create(128, 128, ImageFormat.RGBA_U8));
    }
}
