package dev.adventurecraft.awakening.mixin.client.gui.screen;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import dev.adventurecraft.awakening.client.ScreenshotSaver;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.gui.widget.ExScrollableBaseWidget;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.extension.world.level.storage.ExLevelSummary;
import dev.adventurecraft.awakening.text.LineBreaker;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.SelectWorldScreen;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.world.level.storage.LevelSummary;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SelectWorldScreen.WorldSelectionList.class)
public abstract class MixinWorldSelectionList {

    @Unique private static final int TEXT_OFFSET = 34;

    /** Makes space for the thumbnail of the map. */
    @ModifyVariable(method = "renderEntry", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int moveText(int x) {
        return x + TEXT_OFFSET;
    }

    @Inject(method = "renderEntry", at = @At("TAIL"))
    private void drawThumbnails(int entry, int textX, int y, int height, Tesselator ts, CallbackInfo ci, @Local LevelSummary level) {
        int x = textX - TEXT_OFFSET;
        int width = ((ExScrollableBaseWidget) this).getEntryWidth();
        GL11.glColor4f(1, 1, 1, 1);
        var exLevel = (ExLevelSummary) level;
        exLevel.getMapThumbnail().draw(Minecraft.instance.textures, x, y, 32, 32);
        int screenshotX = x + width - 4 - ScreenshotSaver.ICON_WIDTH;
        exLevel.getScreenshot().draw(
            Minecraft.instance.textures, screenshotX, y, ScreenshotSaver.ICON_WIDTH, ScreenshotSaver.ICON_HEIGHT);
    }

    /** Wraps the name to a second line, and cuts what doesn't fit there. */
    @WrapOperation(
        method = "renderEntry",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/SelectWorldScreen;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V",
            ordinal = 0))
    private void drawName(
        SelectWorldScreen screen, Font font, String name, int x, int y, int color, Operation<Void> draw,
        @Local LevelSummary level, @Share("extraHeight") LocalIntRef extraHeight) {
        int width = ((ExScrollableBaseWidget) this).getEntryWidth() - TEXT_OFFSET - ScreenshotSaver.ICON_WIDTH - 10;
        var exText = (ExTextRenderer) font;
        var lines = LineBreaker.split(TextLayout.of(Node.text(name), StyleSchema.DRAWN), exText, width);
        // Worlds to convert have a message in the third line.
        if (lines.size() > 1 && !level.isRequiresConversion()) {
            draw.call(screen, font, name.substring(0, lines.getFirst().end()), x, y, color);
            name = name.substring(lines.get(1).start());
            y += 10;
            extraHeight.set(10);
        }
        draw.call(screen, font, exText.cutText(name, width), x, y, color);
    }

    /** Leaves only the date and size of "folder (date, size)". The tooltip shows the folder. */
    @WrapOperation(
        method = "renderEntry",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/SelectWorldScreen;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V",
            ordinal = 1))
    private void drawDateAndSize(
        SelectWorldScreen screen, Font font, String text, int x, int y, int color, Operation<Void> draw,
        @Local LevelSummary level, @Share("extraHeight") LocalIntRef extraHeight) {
        text = text.substring(level.getLevelId().length() + " (".length(), text.length() - ")".length());
        draw.call(screen, font, text, x, y + extraHeight.get(), color);
    }
}
