package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.client.gui.components.IconButton;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.layout.IntPoint;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.util.FileUtil;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/** A screen that can have a {@link FilePickerWidget}, and passes its input on to it. */
public abstract class FilePickerScreen extends Screen {

    protected static final List<FileColumn> FILE_COLUMNS = List.of(
        FileColumn.NAME, FileColumn.SIZE, FileColumn.MODIFIED);
    protected static final List<FileColumn> IMAGE_COLUMNS = List.of(
        FileColumn.NAME, FileColumn.DIMENSIONS, FileColumn.IMAGE_FORMAT, FileColumn.SIZE, FileColumn.MODIFIED);
    private static final List<FileColumn> SOUND_COLUMNS = List.of(
        FileColumn.NAME, FileColumn.TITLE, FileColumn.ARTIST, FileColumn.ALBUM,
        FileColumn.DURATION, FileColumn.SOUND_FORMAT, FileColumn.SIZE, FileColumn.MODIFIED);

    private @Nullable FilePickerWidget filePicker;

    /** Removes the picker, as screens also call this to change pages. */
    @Override
    public void init() {
        this.filePicker = null;
    }

    /**
     * Adds a picker to the right half of the screen, from a height down to the bottom.
     *
     * @see FilePickerWidget#FilePickerWidget
     */
    protected void addFilePicker(
        int y,
        List<FileColumn> columns,
        List<Path> files,
        Function<Path, String> toValue,
        Supplier<String> pickedValue,
        Consumer<String> onPick
    ) {
        this.addPicker(y, columns, toValue, pickedValue, onPick).setFiles(files);
    }

    /** Like a file picker, but for other things that have names. */
    protected void addNamePicker(
        int y,
        List<String> names,
        UnaryOperator<String> colorize,
        Supplier<String> pickedName,
        Consumer<String> onPick
    ) {
        this.addPicker(y, List.of(FileColumn.NAME), FilePickerScreen::getFileName, pickedName, onPick)
            .setNames(names, colorize);
    }

    private FilePickerWidget addPicker(
        int y,
        List<FileColumn> columns,
        Function<Path, String> toValue,
        Supplier<String> pickedValue,
        Consumer<String> onPick
    ) {
        int x = this.width / 2;
        var rect = new IntRect(x, y, this.width - x, this.height - y);
        this.filePicker = new FilePickerWidget(this, rect, 16, columns, toValue, pickedValue, onPick);
        return this.filePicker;
    }

    /**
     * Adds a button to the picker that was added last.
     *
     * @see FilePickerWidget#addButton
     */
    protected void addPickerButton(int icon, String tooltipKey, Runnable onClick) {
        this.filePicker.addButton(icon, tooltipKey, onClick);
    }

    protected void addScriptPicker(int y, Supplier<String> pickedScript, Consumer<String> onPick) {
        this.addFilePicker(y, FILE_COLUMNS, this.getScripts(), FilePickerScreen::getFileName, pickedScript, onPick);
        this.addPickerButton(IconButton.RELOAD, "filePicker.reloadScripts", this::reloadScripts);
        this.addPickerButton(IconButton.CLEAR, "filePicker.clearScript", () -> onPick.accept(""));
    }

    /**
     * @param folder "music" or "sound".
     * @param loaded the names of sounds that the game knows. Files added since then don't play yet.
     */
    protected void addSoundPicker(
        int y,
        String folder,
        List<String> loaded,
        Supplier<String> pickedSound,
        Consumer<String> onPick
    ) {
        Function<Path, String> toSound = path -> ExWorld.getSoundName(folder, getFileName(path));
        List<Path> files = this.getMapFiles(folder)
            .stream()
            .filter(path -> loaded.contains(toSound.apply(path)))
            .toList();
        this.addFilePicker(y, SOUND_COLUMNS, files, toSound, pickedSound, onPick);
    }

    private void reloadScripts() {
        ((ExWorld) this.minecraft.level).getScriptHandler().loadScripts();
        if (this.filePicker != null) {
            this.filePicker.setFiles(this.getScripts());
        }
    }

    /** The files in a folder of the map. */
    protected List<Path> getMapFiles(String folder) {
        return FileUtil.listFiles(new File(((ExWorld) this.minecraft.level).getLevelDir(), folder));
    }

    private List<Path> getScripts() {
        return ((ExWorld) this.minecraft.level).getScriptHandler().getFiles();
    }

    protected static String getFileName(Path path) {
        return path.getFileName().toString();
    }

    /** Whether the search of the picker takes the keys. */
    protected boolean isSearching() {
        return this.filePicker != null && this.filePicker.isSearching();
    }

    /** Whether the button is part of the picker, so that the screen must ignore it. */
    protected boolean clickPickerButton(Button button) {
        return this.filePicker != null && this.filePicker.buttonClicked(button);
    }

    @Override
    public void mouseEvent() {
        super.mouseEvent();
        if (this.filePicker != null) {
            this.filePicker.onMouseEvent();
        }
    }

    @Override
    protected void keyPressed(char codepoint, int key) {
        super.keyPressed(codepoint, key);
        if (this.filePicker != null) {
            this.filePicker.charTyped(codepoint, key);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        super.mouseClicked(mouseX, mouseY, button);
        if (this.filePicker != null) {
            this.filePicker.clicked(new IntPoint(mouseX, mouseY), button);
        }
    }

    @Override
    public void tick() {
        if (this.filePicker != null) {
            this.filePicker.tick();
        }
    }

    @Override
    public void render(int mouseX, int mouseY, float tickTime) {
        if (this.filePicker != null) {
            this.filePicker.render(new IntPoint(mouseX, mouseY), tickTime);
        }
        super.render(mouseX, mouseY, tickTime);
        if (this.filePicker != null) {
            this.filePicker.renderButtonTooltip(new IntPoint(mouseX, mouseY));
        }
    }
}
