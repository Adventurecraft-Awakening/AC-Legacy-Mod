package dev.adventurecraft.awakening.extension.client.model;

import net.minecraft.client.model.Polygon;
import net.minecraft.client.model.Vertex;

public interface ExTexturedQuad {

    static Polygon create(Vertex[] vertices, int u0, int v0, int u1, int v1, int texWidth, int texHeight) {
        var quad = new Polygon(vertices);
        // A tenth of a pixel, so that the pixels next to the face don't show at its edges.
        float trimU = 0.1F / texWidth;
        float trimV = 0.1F / texHeight;
        if (u1 < u0) {
            trimU = -trimU;
        }

        if (v1 < v0) {
            trimV = -trimV;
        }

        vertices[0] = vertices[0].remap((float) u1 / (float) texWidth - trimU, (float) v0 / (float) texHeight + trimV);
        vertices[1] = vertices[1].remap((float) u0 / (float) texWidth + trimU, (float) v0 / (float) texHeight + trimV);
        vertices[2] = vertices[2].remap((float) u0 / (float) texWidth + trimU, (float) v1 / (float) texHeight - trimV);
        vertices[3] = vertices[3].remap((float) u1 / (float) texWidth - trimU, (float) v1 / (float) texHeight - trimV);
        return quad;
    }

    static Polygon create(Vertex[] vertices, int u0, int v0, int u1, int v1) {
        return create(vertices, u0, v0, u1, v1, 64, 32);
    }
}
