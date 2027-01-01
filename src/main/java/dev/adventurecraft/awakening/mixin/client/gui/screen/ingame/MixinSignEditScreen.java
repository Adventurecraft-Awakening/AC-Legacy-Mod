package dev.adventurecraft.awakening.mixin.client.gui.screen.ingame;

import dev.adventurecraft.awakening.common.ClipboardHandler;
import dev.adventurecraft.awakening.text.TextInput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.SignEditScreen;
import net.minecraft.world.level.tile.entity.SignTileEntity;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SignEditScreen.class)
public abstract class MixinSignEditScreen extends Screen {

    /** As in vanilla's keyPressed; SignTileEntity.load cuts longer lines. */
    @Unique private static final int MAX_LINE_LENGTH = 15;

    @Shadow private SignTileEntity sign;
    @Shadow private int line;

    /**
     * Keeps the line selected in every frame, and SignRenderer blinks only its markers. Vanilla selects it in half
     * of the frames, and puts back -1 after drawing the sign.
     */
    @Inject(method = "render", at = @At("HEAD"))
    private void selectLine(int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        this.sign.selectedLine = this.line;
    }

    @Redirect(
        method = "keyPressed",
        at = @At(
            value = "INVOKE",
            target = "Ljava/lang/String;indexOf(I)I"))
    private int allowFormatCodes(String allowedChars, int ch) {
        return TextInput.isAllowed((char) ch) ? 0 : -1;
    }

    @Inject(
        method = "keyPressed",
        at = @At("HEAD"),
        cancellable = true)
    private void paste(char eventCharacter, int eventKey, CallbackInfo ci) {
        boolean ctrlDown = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
        boolean metaDown = Keyboard.isKeyDown(Keyboard.KEY_LMETA) || Keyboard.isKeyDown(Keyboard.KEY_RMETA);
        if (eventKey == Keyboard.KEY_V && (ctrlDown || metaDown)) {
            this.line = TextInput.paste(this.sign.messages, this.line, MAX_LINE_LENGTH, ClipboardHandler.getClipboard());
            ci.cancel();
        }
    }
}
