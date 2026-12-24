package dev.adventurecraft.awakening.mixin.client.gui.screen;

import dev.adventurecraft.awakening.extension.client.ExMinecraft;
import dev.adventurecraft.awakening.extension.client.gui.screen.ExScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public abstract class MixinScreen implements ExScreen {

    @Shadow protected Minecraft minecraft;
    @Shadow public Font font;

    @Unique private boolean disableInputGrabbing = false;

    /** Makes the function keys work in menus. The menu still gets the key afterwards. */
    @Inject(method = "keyboardEvent", at = @At("HEAD"))
    private void pressFunctionKey(CallbackInfo ci) {
        // Menus with text fields turn on key repeat, which would toggle over and over.
        if (!Keyboard.getEventKeyState() || Keyboard.isRepeatEvent()) {
            return;
        }
        if (this.ac$allowsFunctionKeys()) {
            ((ExMinecraft) this.getMinecraft()).ac$pressFunctionKey(Keyboard.getEventKey());
        }
    }

    public @Override Minecraft getMinecraft() {
        if (this.minecraft == null) {
            return Minecraft.instance;
        }
        return this.minecraft;
    }

    public @Override Font getFont() {
        if (this.font == null) {
            return this.getMinecraft().font;
        }
        return this.font;
    }

    public @Override boolean isDisabledInputGrabbing() {
        return this.disableInputGrabbing;
    }

    public @Override void setDisabledInputGrabbing(boolean value) {
        this.disableInputGrabbing = value;
    }
}
