package dev.adventurecraft.awakening.extension.world.level.storage;

import dev.adventurecraft.awakening.client.gui.Thumbnail;
import net.minecraft.client.renderer.Textures;

public interface ExLevelSummary {

    /** Of the map that the save was made from. */
    Thumbnail getMapThumbnail();

    /** Taken when the save was left. */
    Thumbnail getScreenshot();

    void releaseThumbnails(Textures textures);
}
