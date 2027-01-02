package dev.adventurecraft.awakening.common;

import dev.adventurecraft.awakening.client.gui.Thumbnail;

import javax.annotation.Nullable;
import java.io.File;

public class AC_MapInfo {

    public String name;
    public String description1;
    public String description2;
    public final Thumbnail thumbnail;

    public AC_MapInfo(String name, String description1, String description2, File directory) {
        this.name = name;
        this.description1 = description1;
        this.description2 = description2;
        if (this.description1 == null) {
            this.description1 = "";
        }

        if (this.description2 == null) {
            this.description2 = "";
        }

        this.thumbnail = createThumbnail(directory);
    }

    /** @param directory of the map, or null if it isn't known */
    public static Thumbnail createThumbnail(@Nullable File directory) {
        File file = directory == null ? null : new File(directory, "thumbnail.png");
        return new Thumbnail(file, "/gui/unknown_pack.png");
    }
}
