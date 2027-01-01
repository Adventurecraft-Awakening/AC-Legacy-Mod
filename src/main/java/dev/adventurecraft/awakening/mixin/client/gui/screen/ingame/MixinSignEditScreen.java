package dev.adventurecraft.awakening.mixin.client.gui.screen.ingame;

import dev.adventurecraft.awakening.client.gui.components.SignBox;
import dev.adventurecraft.awakening.extension.client.gui.screen.ExSignEditScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.SignEditScreen;
import net.minecraft.world.level.tile.entity.SignTileEntity;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SignEditScreen.class)
public abstract class MixinSignEditScreen extends Screen implements ExSignEditScreen {

    @Shadow private SignTileEntity sign;
    @Shadow private int line;

    @Unique private SignBox signBox;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void createBox(SignTileEntity sign, CallbackInfo ci) {
        this.signBox = new SignBox(sign.messages, sign.level.isClientSide);
    }

    public @Override SignBox ac$getSignBox() {
        return this.signBox;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void tickBox(CallbackInfo ci) {
        this.signBox.tick();
    }

    /**
     * Selects the line in every frame, which tells SignRenderer to draw the box. Vanilla selects it in half of the
     * frames, and puts back -1 after drawing the sign.
     */
    @Inject(method = "render", at = @At("HEAD"))
    private void selectLine(int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        this.signBox.updateSign();
        this.line = this.signBox.caretLine();
        this.sign.selectedLine = this.line;
    }

    @SuppressWarnings("OverwriteAuthorRequired")
    @Overwrite
    public void keyPressed(char eventCharacter, int eventKey) {
        if (eventKey == Keyboard.KEY_ESCAPE) {
            this.signBox.discard();
            super.keyPressed(eventCharacter, eventKey); // Closes the screen.
        }
        else {
            this.signBox.charTyped(eventCharacter, eventKey);
        }
    }

    /** Vanilla only does this for "Done", so the text would be lost after leaving in another way. */
    @Inject(method = "removed", at = @At("TAIL"))
    private void saveSign(CallbackInfo ci) {
        this.sign.setChanged();
    }
}
