package dev.adventurecraft.awakening.mixin.client.gui.screen.menu;

import dev.adventurecraft.awakening.extension.client.gui.screen.ExScreen;
import net.minecraft.client.gui.screens.ControlsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ControlsScreen.class)
public abstract class MixinControlsScreen implements ExScreen {

    @Shadow private int selectedKey;

    /** While a control waits for its new key, a function key is bound instead. */
    public @Override boolean ac$allowsFunctionKeys() {
        return this.selectedKey < 0;
    }
}
