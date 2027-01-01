package dev.adventurecraft.awakening.extension.client.model;

import org.lwjgl.util.vector.Matrix4f;

public interface ExCuboid {

    /** Sizes can have fractions, which the texture leaves out. */
    void addBoxInverted(float x, float y, float z, float sizeX, float sizeY, float sizeZ, float inflate);

    void setTWidth(int value);

    void setTHeight(int value);

    boolean canRender();

    void render();

    void translateTo(Matrix4f transform);
}
