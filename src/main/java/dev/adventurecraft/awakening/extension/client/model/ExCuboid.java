package dev.adventurecraft.awakening.extension.client.model;

import net.minecraft.client.model.Polygon;

public interface ExCuboid {

    /** Sizes can have fractions, which the texture leaves out. */
    void addBoxInverted(float x, float y, float z, float sizeX, float sizeY, float sizeZ, float inflate);

    void setTWidth(int value);

    void setTHeight(int value);

    Polygon[] getFaces();
}
