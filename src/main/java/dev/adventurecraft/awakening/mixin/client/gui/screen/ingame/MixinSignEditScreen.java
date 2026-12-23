package dev.adventurecraft.awakening.mixin.client.gui.screen.ingame;

import dev.adventurecraft.awakening.client.gui.TextInput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.SignEditScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SignEditScreen.class)
public abstract class MixinSignEditScreen extends Screen {

    @Redirect(
        method = "keyPressed",
        at = @At(
            value = "INVOKE",
            target = "Ljava/lang/String;indexOf(I)I"))
    private int allowFormatCodes(String allowedChars, int ch) {
        return TextInput.isAllowed((char) ch) ? 0 : -1;
    }
}
