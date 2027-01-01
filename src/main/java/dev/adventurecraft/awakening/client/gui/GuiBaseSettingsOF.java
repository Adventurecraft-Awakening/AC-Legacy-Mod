package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.client.options.OptionOF;
import net.minecraft.client.Option;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.OptionButton;
import net.minecraft.client.gui.components.SliderButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.I18n;

public abstract class GuiBaseSettingsOF extends Screen implements OptionTooltipProvider {

    protected Screen prevScreen;
    protected String title;
    protected Options options;
    private final OptionTooltip tooltip = new OptionTooltip();

    public GuiBaseSettingsOF(Screen prevScreen, Options options, String title) {
        this.prevScreen = prevScreen;
        this.options = options;
        this.title = title;
    }

    @Override
    public void init() {
        I18n ts = I18n.getInstance();
        int index = 0;
        Option[] options = getOptions();

        for (Option option : options) {
            int x = this.width / 2 - 155 + index % 2 * 160;
            int y = this.height / 6 + 24 * (index / 2);

            int id = option.getId();
            String text = this.options.getMessage(option);

            if (!option.isProgress()) {
                this.buttons.add(new OptionButton(id, x, y, option, text));
            } else {
                this.buttons.add(new SliderButton(id, x, y, option, text, this.options.getProgressValue(option)));
            }

            ++index;
        }

        this.buttons.add(new Button(200, this.width / 2 - 100, this.height / 6 + 168, ts.get("gui.done")));
    }

    @Override
    protected void buttonClicked(Button button) {
        if (!button.active) {
            return;
        }

        if (button.id < 100 && button instanceof OptionButton opButton) {
            this.options.toggle(opButton.getOption(), 1);
            button.message = this.options.getMessage(Option.getItem(button.id));
        }

        if (button.id == 200) {
            this.minecraft.options.save();
            this.minecraft.setScreen(this.prevScreen);
        }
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

    @Override
    public void render(int mouseX, int mouseY, float var3) {
        I18n ts = I18n.getInstance();

        this.renderBackground();
        this.drawCenteredString(this.font, ts.get(this.title), this.width / 2, 20, 16777215);

        super.render(mouseX, mouseY, var3);

        this.tooltip.render(this, mouseX, mouseY);
    }
}
