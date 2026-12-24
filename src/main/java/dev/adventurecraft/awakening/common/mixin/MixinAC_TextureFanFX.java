package dev.adventurecraft.awakening.common.mixin;

import dev.adventurecraft.awakening.common.AC_TextureFanFX;
import dev.adventurecraft.awakening.extension.client.ExTextureManager;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.mixin.client.render.MixinTextureBinder;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(AC_TextureFanFX.class)
public abstract class MixinAC_TextureFanFX extends MixinTextureBinder {

    @Override
    public void loadImage(String name, Level world) {
        if (name == null) {
            name = "/misc/fan.png";
        }

        ImageBuffer image = null;
        if (world instanceof ExWorld exWorld) {
            image = exWorld.loadMapTexture(name);
        }

        try {
            if (image == null) {
                image = ((ExTextureManager) Minecraft.instance.textures).getTextureImage(name);
            }
        } catch (Exception ex) {
            Minecraft.instance.gui.addMessage(String.format("Unable to load texture '%s': %s", name, ex));
        }

        try {
            super.loadImage(name, image);
        }
        finally {
            if (image != null) {
                image.close();
            }
        }
    }
}
