package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.client.gui.components.IconButton;
import dev.adventurecraft.awakening.client.gui.components.TooltipButton;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.IntPoint;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.util.FileUtil;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.input.Mouse;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** A screen that can have any number of {@link ListWidget}s, such as file pickers, and passes its input on to them. */
public abstract class ListScreen extends Screen {

    protected static final List<FileColumn> FILE_COLUMNS = List.of(FileColumn.SIZE, FileColumn.MODIFIED);
    protected static final List<FileColumn> IMAGE_COLUMNS = List.of(
        FileColumn.DIMENSIONS, FileColumn.IMAGE_FORMAT, FileColumn.SIZE, FileColumn.MODIFIED);
    private static final List<FileColumn> SOUND_COLUMNS = List.of(
        FileColumn.TITLE, FileColumn.ARTIST, FileColumn.ALBUM,
        FileColumn.DURATION, FileColumn.SOUND_FORMAT, FileColumn.SIZE, FileColumn.MODIFIED);

    private List<ListWidget<?>> lists = List.of();

    /** Removes the lists, as screens also call this to change pages. */
    @Override
    public void init() {
        this.lists = new ArrayList<>(); // Not cleared, as a list may be what calls this.
    }

    /** The right half of the screen, from a height down to the bottom. */
    protected IntRect getRightHalf(int y) {
        int x = this.width / 2;
        return new IntRect(x, y, this.width - x, this.height - y);
    }

    protected void addList(ListWidget<?> list) {
        this.lists.add(list);
    }

    /** @see FilePickerWidget#FilePickerWidget */
    protected FilePickerWidget addFilePicker(
        IntRect area,
        List<FileColumn> columns,
        List<Path> files,
        Function<Path, String> toKey,
        Supplier<String> pickedKey,
        Consumer<String> onPick
    ) {
        var picker = new FilePickerWidget(this, area, columns, toKey, pickedKey, onPick);
        picker.setFiles(files);
        this.addList(picker);
        return picker;
    }

    protected void addScriptPicker(IntRect area, Supplier<String> pickedScript, Consumer<String> onPick) {
        var picker = this.addFilePicker(
            area, FILE_COLUMNS, this.getScripts(), ListScreen::getFileName, pickedScript, onPick);
        picker.addButton(IconButton.RELOAD, "filePicker.reloadScripts", () -> this.reloadScripts(picker));
        picker.addButton(IconButton.CLEAR, "filePicker.clearScript", () -> onPick.accept(""));
    }

    /**
     * @param folder "music" or "sound".
     * @param loaded the names of sounds that the game knows. Files added since then don't play yet.
     */
    protected FilePickerWidget addSoundPicker(
        IntRect area,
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
        return this.addFilePicker(area, SOUND_COLUMNS, files, toSound, pickedSound, onPick);
    }

    private void reloadScripts(FilePickerWidget picker) {
        ((ExWorld) this.minecraft.level).getScriptHandler().loadScripts();
        picker.setFiles(this.getScripts());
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

    /** Whether the search of a list takes the keys. */
    protected boolean isSearching() {
        return this.lists.stream().anyMatch(ListWidget::isSearching);
    }

    /** Whether the button is part of a list, so that the screen must ignore it. */
    protected boolean clickListButton(Button button) {
        return this.lists.stream().anyMatch(list -> list.buttonClicked(button));
    }

    @Override
    public void mouseEvent() {
        super.mouseEvent();
        int x = Mouse.getEventX() * this.width / this.minecraft.width;
        int y = this.height - Mouse.getEventY() * this.height / this.minecraft.height - 1;
        for (ListWidget<?> list : this.lists) {
            if (list.getLayoutRect().contains(new IntPoint(x, y))) {
                list.onMouseEvent();
            }
        }
    }

    @Override
    protected void keyPressed(char codepoint, int key) {
        super.keyPressed(codepoint, key);
        for (ListWidget<?> list : this.lists) {
            list.charTyped(codepoint, key);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        super.mouseClicked(mouseX, mouseY, button);
        for (ListWidget<?> list : this.lists) {
            list.clicked(new IntPoint(mouseX, mouseY), button);
        }
    }

    @Override
    public void tick() {
        for (ListWidget<?> list : this.lists) {
            list.tick();
        }
    }

    @Override
    public void render(int mouseX, int mouseY, float tickTime) {
        for (ListWidget<?> list : this.lists) {
            list.render(new IntPoint(mouseX, mouseY), tickTime);
        }
        super.render(mouseX, mouseY, tickTime);
        this.renderButtonTooltip(mouseX, mouseY);
    }

    private void renderButtonTooltip(int mouseX, int mouseY) {
        for (Button button : (List<Button>) this.buttons) {
            if (button instanceof TooltipButton withTooltip && button.isMouseOver(this.minecraft, mouseX, mouseY)) {
                int width = this.font.width(withTooltip.tooltip) + 8;
                int x = Math.min(mouseX + 8, this.width - width);
                int y = mouseY + 12;
                this.fill(x, y, x + width, y + 14, 0xe0000000);
                this.font.drawShadow(withTooltip.tooltip, x + 4, y + 3, Rgba.WHITE);
            }
        }
    }
}
