package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.layout.IntRect;
import net.minecraft.client.gui.screens.Screen;

import java.nio.file.Path;
import java.util.List;

/** The sounds or the music of the map. Their keys are the names that the game has for them. */
public abstract class SoundPicker extends FilePickerWidget {

    private static final List<FileColumn> SOUND_COLUMNS = List.of(
        FileColumn.TITLE, FileColumn.ARTIST, FileColumn.ALBUM,
        FileColumn.DURATION, FileColumn.SOUND_FORMAT, FileColumn.SIZE, FileColumn.MODIFIED);

    private final String folder;

    /**
     * @param folder "music" or "sound".
     * @param loaded the names of sounds that the game knows. Files added since then don't play yet.
     */
    public SoundPicker(Screen parent, IntRect layoutRect, String folder, List<String> loaded) {
        super(parent, layoutRect, SOUND_COLUMNS);
        this.folder = folder;
        this.setFiles(this.getMapFiles(folder).stream().filter(file -> loaded.contains(this.getKey(file))).toList());
    }

    @Override
    protected String getKey(Path file) {
        return ExWorld.getSoundName(this.folder, super.getKey(file));
    }
}
