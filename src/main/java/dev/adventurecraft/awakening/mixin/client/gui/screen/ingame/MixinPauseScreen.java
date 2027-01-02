package dev.adventurecraft.awakening.mixin.client.gui.screen.ingame;

import dev.adventurecraft.awakening.extension.client.ExMinecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PauseScreen.class)
public abstract class MixinPauseScreen extends Screen {

    /** Not in setLevel, which also saves after a crash, when drawing could fail again and lose the save. */
    @Inject(
        method = "buttonClicked",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;setLevel(Lnet/minecraft/world/level/Level;)V"))
    private void saveLevelIcon(Button button, CallbackInfo ci) {
        ((ExMinecraft) this.minecraft).saveLevelIcon();
    }
}
