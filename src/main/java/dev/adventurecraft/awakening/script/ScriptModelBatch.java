package dev.adventurecraft.awakening.script;

import dev.adventurecraft.awakening.extension.client.render.ExTesselator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.client.renderer.Textures;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.vector.Matrix4f;

/** Draws script models that follow each other at once, if they have the same texture and color. */
final class ScriptModelBatch {

    /** The floats of a face: x, y, z, u and v of its four corners, and the normal. */
    static final int FACE_SIZE = 4 * 5 + 3;

    private final Textures textures = Minecraft.instance.textures;
    private final Tesselator tesselator = Tesselator.instance;
    private Style style;

    /** The color is exact, as it can be above 1. */
    private record Style(String texture, float r, float g, float b, float a) {
    }

    void setStyle(String texture, ScriptVec4 color) {
        if ((texture == null || texture.isEmpty()) && this.style != null) {
            // The one of the model before it stays bound.
            texture = this.style.texture;
        }
        float alpha = (float) color.getA();
        if (!(alpha < 1.0F)) {
            alpha = 1.0F; // Also if it isn't a number.
        }
        var style = new Style(texture, (float) color.getR(), (float) color.getG(), (float) color.getB(), alpha);
        if (style.equals(this.style)) {
            return;
        }
        this.end();

        if (texture != null && !texture.isEmpty()) {
            this.textures.bind(this.textures.loadTexture(texture));
        }
        if (alpha < 1.0F) {
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_BLEND);
        }
        GL11.glColor4f(style.r, style.g, style.b, alpha);
        this.tesselator.begin();
        this.style = style;
    }

    /** Draws what was added since the last change of the style. */
    void end() {
        if (this.style == null) {
            return;
        }
        this.tesselator.end();
        if (this.style.a < 1.0F) {
            GL11.glDisable(GL11.GL_BLEND);
        }
        this.style = null;
    }

    void addFaces(float[] f, Matrix4f m) {
        var ts = (ExTesselator) this.tesselator;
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
