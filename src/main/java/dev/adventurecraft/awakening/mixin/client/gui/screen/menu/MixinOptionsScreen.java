package dev.adventurecraft.awakening.mixin.client.gui.screen.menu;

import dev.adventurecraft.awakening.client.gui.GuiWorldSettingsOF;
import dev.adventurecraft.awakening.client.gui.OptionTooltip;
import dev.adventurecraft.awakening.client.gui.OptionTooltipProvider;
import dev.adventurecraft.awakening.extension.world.ExWorldProperties;
import net.minecraft.client.Option;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.OptionButton;
import net.minecraft.client.gui.components.SliderButton;
import net.minecraft.client.gui.screens.OptionsScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.I18n;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(OptionsScreen.class)
public abstract class MixinOptionsScreen extends Screen implements OptionTooltipProvider {

    @Unique private final OptionTooltip tooltip = new OptionTooltip();

    @Inject(method = "init", at = @At("TAIL"))
    private void addWorldSettings(CallbackInfo ci) {
        I18n ts = I18n.getInstance();

        int x = this.width / 2 - 100;
        int y = this.height / 6 + 72 + 12;
        this.buttons.add(new Button(102, x, y, ts.get("options.of.world")));
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void lockDifficulty(CallbackInfo ci) {
        Level level = this.minecraft.level;
        if (level == null || !((ExWorldProperties) level.levelData).getDifficultyLock()) {
            return;
        }

        for (Object button : this.buttons) {
            if (button instanceof OptionButton optionButton && optionButton.getOption() == Option.DIFFICULTY) {
                optionButton.active = false;
            }
        }
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"))
    private void onWorldButton(Button button, CallbackInfo ci) {
        if (!button.active) {
            return;
        }

        if (button.id == 102) {
            this.minecraft.options.save();
            GuiWorldSettingsOF menu = new GuiWorldSettingsOF(this, this.minecraft.options);
            this.minecraft.setScreen(menu);
        }
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void renderTooltip(int mouseX, int mouseY, float var3, CallbackInfo ci) {
        this.tooltip.render(this, mouseX, mouseY);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int button) {
        // Sliders only call Options.set, which does not save: save when the drag ends.
        boolean slider = button == 0 && this.clickedButton instanceof SliderButton;
        super.mouseReleased(mouseX, mouseY, button);
        if (slider) {
            this.minecraft.options.save();
        }
    }
}
