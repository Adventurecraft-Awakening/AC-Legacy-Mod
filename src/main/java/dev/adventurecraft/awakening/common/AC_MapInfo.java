package dev.adventurecraft.awakening.common;

import dev.adventurecraft.awakening.client.gui.Thumbnail;

import javax.annotation.Nullable;
import java.io.File;
import java.util.List;

public class AC_MapInfo {

    public final String name;
    public final List<String> description;
    public final Thumbnail thumbnail;

    public AC_MapInfo(String name, List<String> description, File directory) {
        this.name = name;
        this.description = description;
        this.thumbnail = createThumbnail(directory);
    }

    /** @param directory of the map, or null if it isn't known */
    public static Thumbnail createThumbnail(@Nullable File directory) {
        File file = directory == null ? null : new File(directory, "thumbnail.png");
        return new Thumbnail(file, "/gui/unknown_pack.png");
    }
}
