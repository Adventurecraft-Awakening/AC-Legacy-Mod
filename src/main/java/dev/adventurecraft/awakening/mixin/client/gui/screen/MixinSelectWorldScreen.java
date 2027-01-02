package dev.adventurecraft.awakening.mixin.client.gui.screen;

import dev.adventurecraft.awakening.common.ScrollableWidget;
import dev.adventurecraft.awakening.common.gui.AC_GuiMapSelect;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.ExMinecraft;
import dev.adventurecraft.awakening.extension.client.gui.widget.ExScrollableBaseWidget;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.extension.world.level.storage.ExLevelSummary;
import dev.adventurecraft.awakening.text.LineBreaker;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.SelectWorldScreen;
import net.minecraft.locale.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

@Mixin(SelectWorldScreen.class)
public abstract class MixinSelectWorldScreen extends Screen {

    @Shadow
    private Button selectButton;

    @Shadow
    private Button deleteButton;

    @Shadow
    private SelectWorldScreen.WorldSelectionList list;

    @Shadow
    private List cachedList;

    @Unique private int lastMouseX;
    @Unique private int lastMouseY;
    @Unique private long mouseStillTime;

    @Shadow
    protected abstract String getLevelId(int id);

    @Shadow
    protected abstract String getLegacyWorldName(int world);

    //@Overwrite TODO: is this needed?
    public void addButtonsX() {
        I18n var1 = I18n.getInstance();
        this.buttons.add(this.selectButton = new Button(1, this.width / 2 - 152, this.height - 28, 100, 20, "Load Save"));
        this.buttons.add(this.deleteButton = new Button(2, this.width / 2 - 50, this.height - 28, 100, 20, var1.get("selectWorld.delete")));
        this.buttons.add(new Button(0, this.width / 2 + 52, this.height - 28, 100, 20, var1.get("gui.cancel")));
        this.selectButton.active = false;
        this.deleteButton.active = false;
    }

    @Redirect(
        method = "buttonClicked",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V",
            ordinal = 1))
    private void openAcMapSelect(Minecraft instance, Screen screen) {
        instance.setScreen(new AC_GuiMapSelect(this, ""));
    }

    @Redirect(
        method = "worldSelected",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V",
            ordinal = 1))
    private void disableOpenScreen(Minecraft instance, Screen screen) {
    }

    @Override
    public void mouseEvent() {
        super.mouseEvent();
        if (this.list instanceof ExScrollableBaseWidget scrollable) {
            scrollable.onMouseEvent();
        }
    }

    /** The list is read again after a world was deleted, or the window resized. */
    @Inject(method = "sort", at = @At("HEAD"))
    private void releaseThumbnails(CallbackInfo ci) {
        if (this.cachedList == null) {
            return;
        }
        for (Object world : this.cachedList) {
            ((ExLevelSummary) world).releaseThumbnails(this.minecraft.textures);
        }
    }

    @Override
    public void removed() {
        super.removed();
        this.releaseThumbnails(null);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void widenEntries(CallbackInfo ci) {
        ((ExScrollableBaseWidget) this.list).setEntryWidth(ScrollableWidget.getWideEntryWidth(this.width));
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void renderWorldTooltip(int mouseX, int mouseY, float tickTime, CallbackInfo ci) {
        long time = System.currentTimeMillis();
        if (Math.abs(mouseX - this.lastMouseX) > 5 || Math.abs(mouseY - this.lastMouseY) > 5) {
            this.lastMouseX = mouseX;
            this.lastMouseY = mouseY;
            this.mouseStillTime = time;
        }

        if (time < this.mouseStillTime + 500) {
            return;
        }
        int world = this.list.getEntryAtPosition(mouseX, mouseY);
        if (world < 0) {
            return;
        }

        File folder = ((ExMinecraft) this.minecraft).getWorldFolder(this.getLevelId(world));
        int width = ((ExScrollableBaseWidget) this.list).getEntryWidth();
        var items = new ArrayList<List<String>>();
        for (String text : new String[]{
            "§7Name: §r" + this.getLegacyWorldName(world),
            "§7Dir: §r" + folder.toPath().toAbsolutePath().normalize()}) {
            var layout = TextLayout.of(Node.text(text), StyleSchema.DRAWN);
            items.add(LineBreaker.splitPath(layout, (ExTextRenderer) this.font, width - 10)
                .stream()
                .map(line -> text.substring(line.start(), line.end()))
                .toList());
        }

        int lineCount = items.stream().mapToInt(List::size).sum();
        int textHeight = 11 * lineCount + 4 * (items.size() - 1) + 6;
        int x = this.width / 2 - width / 2 - 2; // Lines up with the box of the entries.
        int y = Math.min(mouseY + 4, this.height - 64 - textHeight); // Stays above the buttons.
        this.fill(x, y, x + width, y + textHeight, 0xe0000000);
        int lineY = y + 4;
        for (List<String> lines : items) {
            for (String line : lines) {
                this.font.drawShadow(line, x + 5, lineY, 0xdddddd);
                lineY += 11;
            }
            lineY += 4;
        }
    }
}
