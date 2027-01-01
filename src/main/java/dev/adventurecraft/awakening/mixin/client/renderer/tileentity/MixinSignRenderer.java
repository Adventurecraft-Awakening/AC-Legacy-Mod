package dev.adventurecraft.awakening.mixin.client.renderer.tileentity;

import dev.adventurecraft.awakening.layout.Rect;
import dev.adventurecraft.awakening.client.gui.TextInputArea;
import dev.adventurecraft.awakening.client.gui.EditSelection;
import dev.adventurecraft.awakening.client.gui.components.AC_EditBox;
import dev.adventurecraft.awakening.client.gui.components.SignBox;
import dev.adventurecraft.awakening.common.TextRendererState;
import dev.adventurecraft.awakening.extension.client.gui.screen.ExSignEditScreen;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.util.DrawUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.SignModel;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.client.renderer.tileentity.SignRenderer;
import net.minecraft.client.renderer.tileentity.TileEntityRenderer;
import net.minecraft.world.level.tile.Tile;
import net.minecraft.world.level.tile.entity.SignTileEntity;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(SignRenderer.class)
public abstract class MixinSignRenderer extends TileEntityRenderer {

    @Shadow private SignModel signModel;

    @Overwrite
    public void render(SignTileEntity signTileEntity, double x, double y, double z, float partialTick) {
        Tile tile = signTileEntity.getTile();
        float scale = 0.6666667f;

        GL11.glPushMatrix();
        GL11.glTranslatef((float) x + 0.5f, (float) y + 0.75f * scale, (float) z + 0.5f);
        if (tile == Tile.SIGN) {
            float angle = (float) (signTileEntity.getData() * 360) / 16.0f;
            GL11.glRotatef(-angle, 0.0f, 1.0f, 0.0f);
            this.signModel.stick.visible = true;
        }
        else {
            int data = signTileEntity.getData();
            float angle = switch (data) {
                case 2 -> 180.0f;
                case 4 -> 90.0f;
                case 5 -> -90.0f;
                default -> 0.0f;
            };
            GL11.glRotatef(-angle, 0.0f, 1.0f, 0.0f);
            GL11.glTranslatef(0.0f, -0.3125f, -0.4375f);
            this.signModel.stick.visible = false;
        }
        this.bindTexture("/item/sign.png");
        GL11.glPushMatrix();
        GL11.glScalef(scale, -scale, -scale);
        this.signModel.render();
        GL11.glPopMatrix();

        String[] messages = signTileEntity.messages;
        if (!hasMessage(signTileEntity)) {
            GL11.glPopMatrix();
            return;
        }

        float textScale = 0.016666668f * scale;
        GL11.glTranslatef(0.0f, 0.5f * scale, 0.07f * scale);
        GL11.glScalef(textScale, -textScale, textScale);
        GL11.glNormal3f(0.0f, 0.0f, -textScale);
        GL11.glDepthMask(false);

        var state = ((ExTextRenderer) this.getFont()).createState();
        // Only SignEditScreen selects a line, and only while it draws its sign.
        if (signTileEntity.selectedLine != -1 && Minecraft.instance.screen instanceof ExSignEditScreen screen) {
            drawEdited(state, messages, screen.ac$getSignBox());
        }
        else {
            state.setColor(Rgba.BLACK);
            state.begin(Tesselator.instance);
            for (int i = 0; i < messages.length; ++i) {
                state.resetFormat(); // as in vanilla, a color ends with its line
                state.drawText(messages[i], -state.measureText(messages[i]).width() / 2, getLineY(messages, i));
            }
            state.end();
        }
        GL11.glDepthMask(true);
        GL11.glPopMatrix();
    }

    @Unique
    private static int getLineY(String[] messages, int line) {
        return line * 10 - messages.length * 5;
    }

    /** Draws the text with its codes, the selection, and the caret. */
    @Unique
    private static void drawEdited(TextRendererState state, String[] messages, SignBox box) {
        Tesselator ts = Tesselator.instance;
        int caretLine = box.caretLine();
        EditSelection selection = box.getSelectionOrFull();

        DrawUtil.beginFill(ts);
        int lineStart = 0;
        for (int i = 0; i < messages.length; ++i) {
            String message = messages[i];
            int x = -state.measureLiteral(message, 0, message.length()) / 2;
            int y = getLineY(messages, i);
            int from = Math.clamp(selection.absStart() - lineStart, 0, message.length());
            int to = Math.clamp(selection.absEnd() - lineStart, 0, message.length());
            if (from < to) {
                int left = x + state.measureLiteral(message, 0, from);
                int right = left + state.measureLiteral(message, from, to);
                DrawUtil.fillRect(ts, Rect.fromEdges(left - 1, y - 1, right, y + 9), Rgba.fromRgba8(0, 0, 0xff, 0xa0));
            }
            if (i == caretLine && box.getTickCount() / 6 % 2 == 0) {
                int caretX = x + state.measureLiteral(message, 0, box.caretColumn());
                DrawUtil.fillRect(ts, Rect.fromEdges(caretX - 1, y - 1, caretX, y + 9), Rgba.BLACK);
            }
            lineStart += message.length() + 1;
        }
        DrawUtil.endFill(ts);

        state.begin(ts);
        for (int i = 0; i < messages.length; ++i) {
            TextLayout line = AC_EditBox.colorCodes(messages[i]);
            int width = state.measure(line);
            state.drawText(line, -width / 2, getLineY(messages, i), Rgba.BLACK);
        }
        String message = messages[caretLine];
        int width = state.measureLiteral(message, 0, message.length());
        int x = -width / 2;
        int y = getLineY(messages, caretLine);
        int markerWidth = state.measureText("> ").width();
        state.setColor(Rgba.BLACK);
        state.resetFormat();
        state.drawText("> ", x - markerWidth, y);
        state.drawText(" <", x + width, y);
        state.end();

        // Tell the IME where the line is on screen.
        TextInputArea.report(new Rect(x, y, width, 8), x + state.measureLiteral(message, 0, box.caretColumn()));
    }

    @Unique
    private static boolean hasMessage(SignTileEntity sign) {
        if (sign.selectedLine != -1) {
            return true;
        }
        for (String message : sign.messages) {
            if (!message.isEmpty()) {
                return true;
            }
        }
        return false;
    }
}
