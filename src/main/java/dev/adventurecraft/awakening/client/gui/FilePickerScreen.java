package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.layout.IntBorder;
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

/** A screen that can have a {@link FilePickerWidget}, and passes its input on to it. */
public abstract class FilePickerScreen extends Screen {

    private @Nullable FilePickerWidget filePicker;

    /** Removes the picker, as screens also call this to change pages. */
    @Override
    public void init() {
        this.filePicker = null;
    }

    /**
     * Adds a picker from a point to the bottom right of the screen.
     * The left of its top 20 pixels is free for a button.
     *
     * @see FilePickerWidget#FilePickerWidget
     */
    protected void addFilePicker(
        int x,
        int y,
        List<Path> files,
        Function<Path, String> toValue,
        Supplier<String> pickedValue,
        Consumer<String> onPick
    ) {
        var rect = new IntRect(x, y, this.width - x, this.height - y);
        this.filePicker = new FilePickerWidget(this, rect, 16, toValue, pickedValue, onPick);
        this.filePicker.setLayoutBorder(new IntBorder(0, 0, 20, 0));
        this.filePicker.setFiles(files);
    }

    protected void addScriptPicker(int x, int y, Supplier<String> pickedScript, Consumer<String> onPick) {
        this.addFilePicker(x, y, this.getScripts(), FilePickerScreen::getFileName, pickedScript, onPick);
    }

    /**
     * @param folder "music" or "sound".
     * @param loaded the names of sounds that the game knows. Files added since then don't play yet.
     */
    protected void addSoundPicker(
        int x,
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
        this.addFilePicker(x, y, files, toSound, pickedSound, onPick);
    }

    protected void reloadScripts() {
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
    }
}
