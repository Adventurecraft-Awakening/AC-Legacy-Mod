package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.ExTextureManager;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.filesystem.FileIconFlags;
import dev.adventurecraft.awakening.filesystem.FileIconOptions;
import dev.adventurecraft.awakening.filesystem.FileIconRenderer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.*;
import dev.adventurecraft.awakening.text.LineBreaker;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.util.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Tesselator;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** A list of files, with a tooltip for each. A right click shows the file in its folder. */
public class FilePickerWidget extends ListWidget<FileItem> {

    private final List<FileColumn> columns;
    private final Function<Path, String> toValue;

    /**
     * @param toValue what the screen saves for a file, such as its name.
     * @see ListWidget#ListWidget
     */
    public FilePickerWidget(
        Screen parent,
        IntRect layoutRect,
        List<FileColumn> columns,
        Function<Path, String> toValue,
        Supplier<String> pickedValue,
        Consumer<String> onPick
    ) {
        super(parent, layoutRect, 16, withoutTooltipOnly(columns), pickedValue, onPick);
        this.columns = columns;
        this.toValue = toValue;
    }

    private static List<FileColumn> withoutTooltipOnly(List<FileColumn> columns) {
        return columns.stream().filter(column -> !column.isOnlyInTooltip()).toList();
    }

    /** Shows these files instead. */
    public void setFiles(List<Path> files) {
        this.setItems(files.stream().map(file -> new FileItem(file, this.toValue.apply(file))).toList());
    }

    @Override
    protected void itemRightClicked(FileItem item) {
        try {
            DesktopUtil.browseFileDirectory(item.file());
        }
        catch (Exception ex) {
            ACMod.LOGGER.warn("Failed to browse file dir: ", ex);
        }
    }

    /** Breaks text that is wider than the space into lines. Styles end with their line. */
    private List<String> wrapText(String text, int maxWidth) {
        var layout = TextLayout.of(Node.text(text), StyleSchema.DRAWN);
        return LineBreaker.splitPath(layout, (ExTextRenderer) this.client.font, maxWidth)
            .stream()
            .map(line -> text.substring(line.start(), line.end()))
            .toList();
    }

    /** Names and titles can be long, so they are cut, or wrapped. */
    private List<String> getTooltipLines(String label, String text, boolean isWrapped) {
        String line = "§7" + label + ": §r" + text;
        int width = this.getLayoutRect().width() - 10;
        return isWrapped ? this.wrapText(line, width) : List.of(this.cutText(line, width));
    }

    @Override
    public void renderItemTooltip(FileItem item, IntPoint mousePoint) {
        Path path = item.file();
        IntRect layoutRect = this.getLayoutRect();
        boolean isDetailed = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT);
        List<List<String>> items = new ArrayList<>();
        items.add(this.getTooltipLines("Name", item.displayName(), isDetailed));
        for (FileColumn column : this.columns) {
            var cell = item.getCell(column);
            if (cell != null) {
                items.add(this.getTooltipLines(column.getLabel(), column.describe(cell), isDetailed));
            }
        }

        if (isDetailed) {
            items.add(this.getTooltipLines("Dir", FileDisplayUtil.colorizePath(path.getParent().normalize()), true));
        }

        int maxWidth = items.stream().flatMap(List::stream).mapToInt(line -> this.client.font.width(line)).max().orElse(0);
        if (maxWidth == 0) {
            return;
        }

        int lineCount = items.stream().mapToInt(List::size).sum();
        int height = 11 * lineCount + 4 * (items.size() - 1) + 6;
        int x = layoutRect.left(); // Not centered, as it would jump around between files.
        int y = Math.min(mousePoint.y + 4, layoutRect.bot() - height);

        int xEnd = x + maxWidth + 10;
        int yEnd = y + height;

        fillGradient(x, y, xEnd, yEnd, 0xe0000000, 0xe0000000);

        var renderer = FileIconRenderer.getShared();
        if (renderer != null) {
            double size = 32; // scaling test: (Math.sin(System.currentTimeMillis() / 4000.0) + 1.0) * 31 + 1;
            this.renderFileIcon(renderer, path, new Rect(x - 32, y, size, size));
        }

        int lineY = y + 5;
        for (List<String> lines : items) {
            for (String line : lines) {
                this.client.font.drawShadow(line, x + 5, lineY, 14540253);
                lineY += 11;
            }
            lineY += 4;
        }
    }

    private void renderFileIcon(FileIconRenderer renderer, Path path, Rect rect) {
        Rect realRect = GLUtil.projectModelViewProj(rect);
        int realWidth = (int) Math.round(realRect.width());
        int realHeight = (int) Math.round(realRect.height());

        var flags = List.of(FileIconFlags.Icon, FileIconFlags.Symbolic);
        var options = new FileIconOptions(ImageFormat.RGBA_U8, realWidth, realHeight, 1, flags);
        var iconImage = renderer.getIcon(path, options);
        if (iconImage == null) {
            return;
        }

        var ts = Tesselator.instance;
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);

        var texMan = (ExTextureManager) this.client.textures;
        int texId = texMan.loadTexture(iconImage);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);

        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);

        ts.begin();
        DrawUtil.fillRect(ts, rect, new IntCorner(Rgba.WHITE), new Rect(0, 0, 1, 1));
        ts.end();

        texMan.releaseTexture(texId);
    }
}
