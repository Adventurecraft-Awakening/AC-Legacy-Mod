package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.chat.ChatFormat;
import dev.adventurecraft.awakening.common.TextRendererState;
import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.StyleRule;
import dev.adventurecraft.awakening.extension.client.ExTextureManager;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.extension.world.ExWorld;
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

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** A list of files, with a tooltip for each. A right click shows the file in its folder. */
public abstract class FilePickerWidget extends ListWidget<FileItem> {

    public static final List<FileColumn> FILE_COLUMNS = List.of(FileColumn.SIZE, FileColumn.MODIFIED);
    public static final List<FileColumn> IMAGE_COLUMNS = List.of(
        FileColumn.DIMENSIONS, FileColumn.IMAGE_FORMAT, FileColumn.SIZE, FileColumn.MODIFIED);

    private static final StyleRule LABEL_STYLE = ChatFormat.GRAY.toStyle();

    private final List<FileColumn> columns;

    public FilePickerWidget(Screen parent, IntRect layoutRect, List<FileColumn> columns) {
        super(parent, layoutRect, 16, withoutTooltipOnly(columns));
        this.columns = columns;
    }

    private static List<FileColumn> withoutTooltipOnly(List<FileColumn> columns) {
        return columns.stream().filter(column -> !column.isOnlyInTooltip()).toList();
    }

    /** What the screen keeps for a picked file. */
    protected String getKey(Path file) {
        return file.getFileName().toString();
    }

    /** The files in a folder of the map. */
    protected List<Path> getMapFiles(String folder) {
        return FileUtil.listFiles(new File(((ExWorld) this.client.level).getLevelDir(), folder));
    }

    /** Shows the files in a folder of the map instead. */
    public void setFolder(String folder) {
        this.setFiles(this.getMapFiles(folder));
    }

    /** Shows these files instead. */
    public void setFiles(List<Path> files) {
        this.setItems(files.stream().map(file -> new FileItem(file, this.getKey(file))).toList());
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

    /** Names and titles can be long, so they are wrapped, or cut when they are drawn. */
    private static List<TextLayout> getTooltipLines(
        TextRendererState state, String label, Node text, int maxWidth, boolean isWrapped
    ) {
        var labelNode = Node.text(label + ": ", LABEL_STYLE);
        var layout = TextLayout.of(ListNode.of(labelNode, text), StyleSchema.DRAWN);
        if (!isWrapped) {
            return List.of(layout);
        }
        return LineBreaker.splitPath(layout, state::measureLiteral, maxWidth)
            .stream()
            .map(line -> layout.part(line.start(), line.end()))
            .toList();
    }

    @Override
    public void renderItemTooltip(FileItem item, IntPoint mousePoint) {
        Path path = item.file();
        IntRect layoutRect = this.getLayoutRect();
        boolean isDetailed = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT);
        int textWidth = layoutRect.width() - 10;
        TextRendererState state = ((ExTextRenderer) this.client.font).createState();
        List<List<TextLayout>> items = new ArrayList<>();
        items.add(getTooltipLines(state, "Name", item.displayName(), textWidth, isDetailed));
        for (FileColumn column : this.columns) {
            var cell = item.getCell(column);
            if (cell != null) {
                var text = Node.text(column.describe(cell));
                items.add(getTooltipLines(state, column.getLabel(), text, textWidth, isDetailed));
            }
        }

        if (isDetailed) {
            var folder = FileDisplayUtil.colorizePath(path.getParent().normalize());
            items.add(getTooltipLines(state, "Dir", folder, textWidth, true));
        }

        int widest = items.stream().flatMap(List::stream).mapToInt(state::measure).max().orElse(0);
        int maxWidth = Math.min(widest, textWidth);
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

        state.setShadowOffset(1, 1);
        state.begin(Tesselator.instance);
        int lineY = y + 5;
        for (List<TextLayout> lines : items) {
            for (TextLayout line : lines) {
                state.drawText(state.cut(line, textWidth), x + 5, lineY, Rgba.fromRgb8(0xdd, 0xdd, 0xdd));
                lineY += 11;
            }
            lineY += 4;
        }
        state.end();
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
