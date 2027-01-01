package dev.adventurecraft.awakening.script;

import dev.adventurecraft.awakening.extension.client.model.ExCuboid;
import net.minecraft.client.model.geom.ModelPart;
import org.lwjgl.util.vector.Matrix4f;

@SuppressWarnings("unused")
public class ScriptModel extends ScriptModelBase {

    public ScriptModel() {
        this.addToRendering();
    }

    public ScriptModel(int width, int height) {
        this.addToRendering();
        this.textureWidth = width;
        this.textureHeight = height;
    }

    /**
     * Attaches another model, so that it moves and rotates with this one.
     * It no longer follows the entity or model that it was attached to.
     */
    public void add(ScriptModelBase model) {
        model.attachedTo = null;
        model.modelAttachment = this;
    }

    //Old method
    public void addBox(
        String boxName,
        float offsetX, float offsetY, float offsetZ,
        int width, int height, int length,
        int textureOffsetX, int textureOffsetY) {
        this.addBoxExpanded(offsetX, offsetY, offsetZ, width, height, length, textureOffsetX, textureOffsetY, 0.0F);
    }

    public void addBox(
        float offsetX, float offsetY, float offsetZ,
        int width, int height, int length,
        int textureOffsetX, int textureOffsetY) {
        this.addBoxExpanded(offsetX, offsetY, offsetZ, width, height, length, textureOffsetX, textureOffsetY, 0.0F);
    }

    //Old legacy method
    public void addBoxExpanded(
        String boxName,
        float offsetX, float offsetY, float offsetZ,
        int width, int height, int length,
        int textureOffsetX, int textureOffsetY,
        float scale) {
        this.addBoxExpanded(offsetX, offsetY, offsetZ, width, height, length, textureOffsetX, textureOffsetY, scale);
    }

    public void addBoxExpanded(
        float offsetX, float offsetY, float offsetZ,
        int width, int height, int length,
        int textureOffsetX, int textureOffsetY,
        float scale) {
        var cuboid = new ModelPart(textureOffsetX, textureOffsetY);
        ((ExCuboid) cuboid).setTWidth(this.textureWidth);
        ((ExCuboid) cuboid).setTHeight(this.textureHeight);
        ((ExCuboid) cuboid).addBoxInverted(offsetX, offsetY, offsetZ, width, height, length, scale);
        this.boxes.add(cuboid);
    }

    @Override
    protected void transform(float deltaTime, Matrix4f matrix) {
        super.transform(deltaTime, matrix);
        this.moveAndRotate(deltaTime, matrix);
    }
}