package dev.adventurecraft.awakening.common.gui;

import dev.adventurecraft.awakening.client.gui.ListTooltip;
import dev.adventurecraft.awakening.common.AC_MapInfo;
import dev.adventurecraft.awakening.common.AC_MapList;
import dev.adventurecraft.awakening.common.GuiCreateNewMap;
import dev.adventurecraft.awakening.common.ScrollableWidget;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.ExMinecraft;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.layout.*;
import dev.adventurecraft.awakening.text.LineBreaker;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gamemode.SurvivalGameMode;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.OptionButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.locale.I18n;
import org.lwjgl.opengl.GL11;

import java.io.File;
import java.util.List;
import java.util.stream.Collectors;

public class AC_GuiMapSelect extends Screen {

    protected Screen parent;
    private String saveName;
    private AC_MapList mapList;

    private MapListWidget listWidget;

    public AC_GuiMapSelect(Screen parent, String saveName) {
        this.parent = parent;
        this.saveName = saveName;

        this.mapList = new AC_MapList();
    }

    @Override
    public void init() {
        var ts = I18n.getInstance();
        if (this.saveName == null) {
            this.buttons.add(new OptionButton(6, this.width / 2 + 5, this.height - 52, ts.get("gui.done")));
            this.buttons.add(new Button(7, this.width / 2 - 155, this.height - 52, 150, 20, ts.get("mapList.newMap")));
        }
        else {
            this.buttons.add(new OptionButton(6, this.width / 2 - 75, this.height - 52, ts.get("gui.done")));
        }
        this.buttons.add(new OptionButton(0, this.width / 2 - 75, this.height - 28, ts.get("gui.cancel")));

        this.listWidget = new MapListWidget();

        this.mapList.findMaps();
    }

    @Override
    public void removed() {
        super.removed();

        for (AC_MapInfo info : this.listWidget.maps) {
            info.thumbnail.release(this.minecraft.textures);
        }
    }

    @Override
    protected void buttonClicked(Button button) {
        if (!button.active) {
            return;
        }

        if (button.id == 6) {
            AC_MapInfo selectedMap = this.listWidget.selectedMap;
            if (selectedMap == null) {
                this.minecraft.setScreen(this.parent);
            }
            else {
                if (this.saveName != null) {
                    if (this.saveName.isEmpty()) {
                        File gameDir = Minecraft.getWorkingDirectory();
                        File savesDir = new File(gameDir, "saves");
                        int saveIndex = 1;

                        File saveDir;
                        do {
                            this.saveName = String.format("%s - Save %d", selectedMap.name, saveIndex);
                            saveDir = new File(savesDir, this.saveName);
                            ++saveIndex;
                        }
                        while (saveDir.exists());
                    }

                    ((ExMinecraft) this.minecraft).saveMapUsed(this.saveName, selectedMap.name);
                }

                this.minecraft.gameMode = new SurvivalGameMode(this.minecraft);
                ((ExMinecraft) this.minecraft).startWorld(this.saveName, this.saveName, 0L, selectedMap.name);
            }
        }
        else if (button.id == 7) {
            this.minecraft.setScreen(new GuiCreateNewMap(this));
        }
        else if (button.id == 0) {
            this.minecraft.setScreen(this.parent);
        }
    }

    @Override
    public void mouseEvent() {
        super.mouseEvent();
        this.listWidget.onMouseEvent();
    }

    @Override
    public void render(int mouseX, int mouseY, float tickTime) {
        this.renderBackground();

        this.listWidget.render(new IntPoint(mouseX, mouseY), tickTime);

        var translation = I18n.getInstance();
        String title = translation.get(this.saveName == null ? "mapList.editTitle" : "mapList.title");
        this.drawCenteredString(this.font, title, this.width / 2, 16, 16777215);
        super.render(mouseX, mouseY, tickTime);
        this.listWidget.renderTooltip(mouseX, mouseY);
    }

    public void tick() {
        super.tick();
    }

    @Environment(value = EnvType.CLIENT)
    public class MapListWidget extends ScrollableWidget {

        private int hoveredEntry = -1;
        private int selectedEntry = -1;
        private AC_MapInfo selectedMap;
        private List<AC_MapInfo> maps;
        private final ListTooltip tooltip = new ListTooltip();

        public MapListWidget() {
            super(
                AC_GuiMapSelect.this.minecraft,
                new IntRect(0, 0, AC_GuiMapSelect.this.width, AC_GuiMapSelect.this.height),
                36
            );
            int screenWidth = AC_GuiMapSelect.this.width;
            this.setLayoutPadding(new IntBorder((screenWidth - getWideEntryWidth(screenWidth)) / 2, 4));
            this.setLayoutBorder(new IntBorder(0, 0, 32, 64));

            this.maps = AC_GuiMapSelect.this.mapList.getMaps();
        }

        @Override
        protected int getEntryCount() {
            return this.maps.size();
        }

        @Override
        protected void entryClicked(int entryIndex, int buttonIndex, boolean doubleClick) {
            if (buttonIndex != 0) {
                return;
            }

            this.selectedEntry = entryIndex;
            if (entryIndex != -1) {
                this.selectedMap = maps.get(entryIndex);
            }
            else {
                this.selectedMap = null;
            }
        }

        @Override
        protected void beforeEntryRender(Tesselator ts, IntPoint mouseLocation, Point entryLocation) {
            super.beforeEntryRender(ts, mouseLocation, entryLocation);

            this.hoveredEntry = this.getEntryUnderPoint(mouseLocation.asFloat());
        }

        @Override
        protected void renderEntry(Tesselator ts, int entryIndex, Point entryLocation, int entryHeight) {
            AC_MapInfo mapInfo = this.maps.get(entryIndex);
            var exText = (ExTextRenderer) AC_GuiMapSelect.this.font;

            int iconX = (int) entryLocation.x + 2;
            int iconY = (int) entryLocation.y;
            int iconWidth = 32;
            int entryWidth = this.getContentRect().width();

            if (this.selectedEntry == entryIndex || this.hoveredEntry == entryIndex) {
                var selectRect = new Rect(iconX - 2, iconY - 2, entryWidth, entryHeight);

                boolean isHover = this.selectedEntry != entryIndex && this.hoveredEntry == entryIndex;
                var borderColor = new IntCorner(isHover ? 0x80808080 : 0xff808080);
                var backColor = new IntCorner(isHover ? 0x80000000 : 0xff000000);

                GL11.glDisable(GL11.GL_TEXTURE_2D);
                GL11.glEnable(GL11.GL_BLEND);
                ts.begin();
                this.renderContentSelection(ts, selectRect, new Border(1), borderColor, backColor, null, null);
                ts.end();
                GL11.glEnable(GL11.GL_TEXTURE_2D);
                GL11.glDisable(GL11.GL_BLEND);
            }

            mapInfo.thumbnail.draw(this.client.textures, iconX, iconY, 32, 32);

            int textY = iconY;
            int textX = iconX + iconWidth;
            int textWidth = this.getTextWidth();

            exText.drawString(exText.cutText(mapInfo.name, textWidth), textX + 2, textY + 1, 0xFFFFFF, true);
            List<String> lines = this.getShownDescription(mapInfo);
            for (int i = 0; i < lines.size(); i++) {
                exText.drawString(lines.get(i), textX + 2, textY + 12 + i * 10, 0x808080, true);
            }
        }

        private int getTextWidth() {
            return this.getContentRect().width() - 38; // Without the thumbnail.
        }

        /** The first two lines as their author broke them, or if they don't fit, all of them wrapped to two lines. */
        private List<String> getShownDescription(AC_MapInfo map) {
            var exText = (ExTextRenderer) this.client.font;
            int width = this.getTextWidth();
            List<String> lines = map.description.subList(0, Math.min(map.description.size(), 2));
            if (lines.stream().allMatch(line -> exText.measureText(line).width() <= width)) {
                return lines;
            }

            String text = joinLines(map.description);
            var wrapped = LineBreaker.split(TextLayout.of(Node.text(text), StyleSchema.DRAWN), exText, width);
            if (wrapped.size() == 1) {
                return List.of(text);
            }
            String first = text.substring(0, wrapped.getFirst().end());
            return List.of(first, exText.cutText(text.substring(wrapped.get(1).start()), width));
        }

        private static String joinLines(List<String> lines) {
            return lines.stream().map(String::strip).filter(line -> !line.isEmpty()).collect(Collectors.joining(" "));
        }

        /** Shows the name and the whole description, if the entry leaves out some of it. */
        private void renderTooltip(int mouseX, int mouseY) {
            if (!this.tooltip.isVisible(mouseX, mouseY) || this.hoveredEntry < 0) {
                return;
            }
            AC_MapInfo map = this.maps.get(this.hoveredEntry);
            boolean hasWholeName = this.client.font.width(map.name) <= this.getTextWidth();
            if (hasWholeName && joinLines(this.getShownDescription(map)).equals(joinLines(map.description))) {
                return;
            }
            IntRect rect = this.getContentRect();
            String description = String.join("\n", map.description).strip();
            this.tooltip.draw(
                AC_GuiMapSelect.this, rect.left(), rect.width(), mouseY, this.getBorderRect().bot(), map.name, description);
        }
    }
}
