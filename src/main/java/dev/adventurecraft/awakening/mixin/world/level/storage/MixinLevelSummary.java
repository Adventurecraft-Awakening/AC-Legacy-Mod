package dev.adventurecraft.awakening.mixin.world.level.storage;

import dev.adventurecraft.awakening.ACMainThread;
import dev.adventurecraft.awakening.client.ScreenshotSaver;
import dev.adventurecraft.awakening.client.gui.Thumbnail;
import dev.adventurecraft.awakening.common.AC_MapInfo;
import dev.adventurecraft.awakening.extension.client.ExMinecraft;
import dev.adventurecraft.awakening.extension.world.level.storage.ExLevelSummary;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Textures;
import net.minecraft.world.level.storage.LevelSummary;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.io.File;

@Mixin(LevelSummary.class)
public abstract class MixinLevelSummary implements ExLevelSummary {

    @Shadow @Final private String levelId;

    @Unique private Thumbnail mapThumbnail;
    @Unique private Thumbnail screenshot;

    @Override
    public Thumbnail getMapThumbnail() {
        if (this.mapThumbnail == null) {
            var mc = (ExMinecraft) Minecraft.instance;
            // Worlds from vanilla have no map, which getMapUsed would log as an error.
            boolean hasMap = new File(mc.getWorldFolder(this.levelId), "map.txt").exists();
            String map = hasMap ? mc.getMapUsed(this.levelId) : null;
            this.mapThumbnail = AC_MapInfo.createThumbnail(map == null ? null : new File(ACMainThread.getMapsDirectory(), map));
        }
        return this.mapThumbnail;
    }

    @Override
    public Thumbnail getScreenshot() {
        if (this.screenshot == null) {
            File folder = ((ExMinecraft) Minecraft.instance).getWorldFolder(this.levelId);
            this.screenshot = new Thumbnail(new File(folder, ScreenshotSaver.ICON_NAME), null);
        }
        return this.screenshot;
    }

    @Override
    public void releaseThumbnails(Textures textures) {
        if (this.mapThumbnail != null) {
            this.mapThumbnail.release(textures);
        }
        if (this.screenshot != null) {
            this.screenshot.release(textures);
        }
    }
}
