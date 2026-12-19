package dev.adventurecraft.awakening.mixin.client.util;

import dev.adventurecraft.awakening.extension.client.util.ExFrustum;
import net.minecraft.client.renderer.culling.FrustumData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(FrustumData.class)
public abstract class MixinFrustum implements ExFrustum {

    @Shadow public float[][] m_Frustum;

    @Overwrite
    public boolean cubeInFrustum(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        float[][] frustum = this.m_Frustum;
        for (int i = 0; i < 6; ++i) {
            float[] mat = frustum[i];
            double m0 = mat[0];
            double m1 = mat[1];
            double m2 = mat[2];
            double m3 = mat[3];

            double m0aX = m0 * minX;
            double m0bX = m0 * maxX;
            double m1aY = m1 * minY;
            double m1bY = m1 * maxY;
            double m2aZm3 = (m2 * minZ) + m3;
            double m2bZm3 = (m2 * maxZ) + m3;

            boolean b0 = m0aX + m1aY + m2aZm3 < 0.0;
            boolean b1 = m0bX + m1aY + m2aZm3 < 0.0;
            boolean b2 = m0aX + m1bY + m2aZm3 < 0.0;
            boolean b3 = m0bX + m1bY + m2aZm3 < 0.0;
            boolean b4 = m0aX + m1aY + m2bZm3 < 0.0;
            boolean b5 = m0bX + m1aY + m2bZm3 < 0.0;
            boolean b6 = m0aX + m1bY + m2bZm3 < 0.0;
            boolean b7 = m0bX + m1bY + m2bZm3 < 0.0;

            if (b0 && b1 && b2 && b3 && b4 && b5 && b6 && b7) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean isBoxInFrustumFully(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        float[][] frustum = this.m_Frustum;
        for (int i = 0; i < 6; ++i) {
            float[] mat = frustum[i];
            double m0 = mat[0];
            double m1 = mat[1];
            double m2 = mat[2];
            double m3 = mat[3];

            double m0aX = m0 * minX;
            double m0bX = m0 * maxX;
            double m1aY = m1 * minY;
            double m1bY = m1 * maxY;
            double m2aZm3 = (m2 * minZ) + m3;
            double m2bZm3 = (m2 * maxZ) + m3;

            boolean b0 = m0aX + m1aY + m2aZm3 <= 0.0;
            boolean b1 = m0bX + m1aY + m2aZm3 <= 0.0;
            boolean b2 = m0aX + m1bY + m2aZm3 <= 0.0;
            boolean b3 = m0bX + m1bY + m2aZm3 <= 0.0;
            boolean b4 = m0aX + m1aY + m2bZm3 <= 0.0;
            boolean b5 = m0bX + m1aY + m2bZm3 <= 0.0;
            boolean b6 = m0aX + m1bY + m2bZm3 <= 0.0;
            boolean b7 = m0bX + m1bY + m2bZm3 <= 0.0;

            if (i < 4) {
                if (b0 || b1 || b2 || b3 || b4 || b5 || b6 || b7) {
                    return false;
                }
            }
            else if (b0 && b1 && b2 && b3 && b4 && b5 && b6 && b7) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int classifyBox(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        int result = INSIDE;
        float[][] frustum = this.m_Frustum;
        for (int i = 0; i < 6; ++i) {
            float[] plane = frustum[i];
            // The plane's value at the box's nearest and farthest corners.
            double x0 = plane[0] * minX;
            double x1 = plane[0] * maxX;
            double y0 = plane[1] * minY;
            double y1 = plane[1] * maxY;
            double z0 = plane[2] * minZ;
            double z1 = plane[2] * maxZ;
            double max = plane[3] + Math.max(x0, x1) + Math.max(y0, y1) + Math.max(z0, z1);
            if (max < 0.0) {
                return OUTSIDE;
            }
            double min = plane[3] + Math.min(x0, x1) + Math.min(y0, y1) + Math.min(z0, z1);
            if (min <= 0.0) {
                result = PARTIAL;
            }
        }
        return result;
    }

    @Override
    public boolean isBoxBeyondDepth(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double depth) {
        // Plane 5 is the near plane (clip column 3 + column 2), normalized: its value at a point is
        // the point's eye depth minus the near distance. The box's nearest corner takes the
        // smaller term on each axis.
        float[] near = this.m_Frustum[5];
        double nearest = near[3] +
            Math.min(near[0] * minX, near[0] * maxX) +
            Math.min(near[1] * minY, near[1] * maxY) +
            Math.min(near[2] * minZ, near[2] * maxZ);
        return nearest > depth;
    }

    @Override
    public boolean isBoxWithinDepth(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double depth) {
        // As isBoxBeyondDepth, with the farthest corner: the larger term on each axis.
        float[] near = this.m_Frustum[5];
        double farthest = near[3] +
            Math.max(near[0] * minX, near[0] * maxX) +
            Math.max(near[1] * minY, near[1] * maxY) +
            Math.max(near[2] * minZ, near[2] * maxZ);
        return farthest <= depth;
    }
}
