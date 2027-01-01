package dev.adventurecraft.awakening.client.renderer;

import dev.adventurecraft.awakening.extension.client.model.ExTexturedQuad;
import dev.adventurecraft.awakening.extension.client.render.ExTesselator;
import net.minecraft.client.model.Polygon;
import net.minecraft.client.model.Vertex;
import net.minecraft.client.renderer.Tesselator;
import org.lwjgl.util.vector.Matrix4f;

/** The faces of a part of a model. They are moved on the CPU, so that many parts fit into one draw. */
public final class ModelFaces {

    /** Of a face: x, y, z, u and v of its four corners, and the normal. */
    private static final int FACE_SIZE = 4 * 5 + 3;

    private final float[] values;

    public ModelFaces(Polygon[] faces, float scale) {
        this.values = new float[faces.length * FACE_SIZE];
        int i = 0;
        for (Polygon face : faces) {
            for (Vertex vertex : face.vertices) {
                this.values[i++] = (float) vertex.pos.x * scale;
                this.values[i++] = (float) vertex.pos.y * scale;
                this.values[i++] = (float) vertex.pos.z * scale;
                this.values[i++] = vertex.u;
                this.values[i++] = vertex.v;
            }
            var normal = ExTexturedQuad.getNormal(face);
            this.values[i++] = (float) normal.x;
            this.values[i++] = (float) normal.y;
            this.values[i++] = (float) normal.z;
        }
    }

    public void addTo(Tesselator tesselator, Matrix4f m) {
        var ts = (ExTesselator) tesselator;
        float[] f = this.values;
        for (int i = 0; i < f.length; i += FACE_SIZE) {
            float x = f[i + 20], y = f[i + 21], z = f[i + 22];
            float nX = m.m00 * x + m.m10 * y + m.m20 * z;
            float nY = m.m01 * x + m.m11 * y + m.m21 * z;
            float nZ = m.m02 * x + m.m12 * y + m.m22 * z;
            float scale = 1.0F / (float) Math.sqrt(nX * nX + nY * nY + nZ * nZ);
            ts.ac$normal32(nX * scale, nY * scale, nZ * scale);

            for (int j = i; j < i + 20; j += 5) {
                x = f[j];
                y = f[j + 1];
                z = f[j + 2];
                ts.ac$vertexUV(
                    m.m00 * x + m.m10 * y + m.m20 * z + m.m30,
                    m.m01 * x + m.m11 * y + m.m21 * z + m.m31,
                    m.m02 * x + m.m12 * y + m.m22 * z + m.m32,
                    f[j + 3], f[j + 4]);
            }
        }
    }
}
