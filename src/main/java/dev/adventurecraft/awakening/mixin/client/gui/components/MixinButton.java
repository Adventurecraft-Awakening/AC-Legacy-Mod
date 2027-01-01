package dev.adventurecraft.awakening.mixin.client.gui.components;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.adventurecraft.awakening.extension.client.gui.components.ExButton;
import net.minecraft.client.gui.components.Button;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Button.class)
public abstract class MixinButton implements ExButton {

    @Unique private static final int TEXTURE_WIDTH = 200;
    @Unique private static final int TEXTURE_EDGE = 4;

    @Shadow public int x;
    @Shadow public int y;
    @Shadow public int width;
    @Shadow public int height;

    public @Override void setRect(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.width = w;
        this.height = h;
    }

    /**
     * Buttons are drawn as a left and a right half. Halves that are wider than the texture repeat its middle,
     * as the pixels next to it are white.
     */
    @WrapOperation(
        method = "render",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/Button;blit(IIIIII)V")
    )
    private void repeatTexture(
        Button self, int x, int y, int u, int v, int width, int height, Operation<Void> original
    ) {
        if (width <= TEXTURE_WIDTH) {
            original.call(self, x, y, u, v, width, height);
            return;
        }

        boolean isLeft = u == 0;
        int edgeWidth = TEXTURE_WIDTH - TEXTURE_EDGE;
        int edgeX = isLeft ? x : x + width - edgeWidth;
        original.call(self, edgeX, y, isLeft ? 0 : TEXTURE_EDGE, v, edgeWidth, height);

        int middleX = isLeft ? x + edgeWidth : x;
        int middleEnd = middleX + width - edgeWidth;
        while (middleX < middleEnd) {
            int part = Math.min(middleEnd - middleX, edgeWidth - TEXTURE_EDGE);
            original.call(self, middleX, y, TEXTURE_EDGE, v, part, height);
            middleX += part;
        }
    }
}
