import java.util.Random;

/**
 * Cost of ExFrustum.classifyBox in four forms: the current double code, the same code in float,
 * double with each plane's nearest and farthest corner picked once per frame, and int32 16.16
 * fixed point with that corner pick. Boxes are 64-block cubes on a grid within 2048 blocks of the
 * camera; the planes are random, not a real view frustum, so compare the forms with each other
 * rather than reading the absolute times. Prints ns per box for 6 plane sets, then checks that
 * float and double classify every box the same.
 * Usage: java scripts/FrustumBench.java
 */
public class FrustumBench {
    static final int OUTSIDE = 0, PARTIAL = 1, INSIDE = 2;

    static float[][] frustum = new float[6][4];
    static double camX = 1234.37, camY = 70.81, camZ = -987.12;

    // Per-frame precomputed for the selected-corner variants.
    static double[] dn = new double[18];
    static double[] dd = new double[6];
    static int[] in = new int[18];
    static int[] id = new int[6];
    static int[] sel = new int[18]; // 1 if normal component >= 0 (max corner is the max coord)
    static long originX, originY, originZ;

    static void makePlanes(Random r) {
        for (int i = 0; i < 6; i++) {
            double x = r.nextGaussian(), y = r.nextGaussian(), z = r.nextGaussian();
            double l = Math.sqrt(x * x + y * y + z * z);
            frustum[i][0] = (float) (x / l);
            frustum[i][1] = (float) (y / l);
            frustum[i][2] = (float) (z / l);
            frustum[i][3] = (float) (r.nextDouble() * 1500);
        }
        originX = (long) Math.floor(camX);
        originY = (long) Math.floor(camY);
        originZ = (long) Math.floor(camZ);
        for (int i = 0; i < 6; i++) {
            float[] p = frustum[i];
            for (int a = 0; a < 3; a++) {
                dn[i * 3 + a] = p[a];
                in[i * 3 + a] = (int) Math.round(p[a] * 65536.0);
                sel[i * 3 + a] = p[a] >= 0 ? 1 : 0;
            }
            // Plane value relative to the integer origin.
            double d = p[3] - p[0] * (camX - originX) - p[1] * (camY - originY) - p[2] * (camZ - originZ);
            dd[i] = d;
            id[i] = (int) Math.round(d * 65536.0);
        }
    }

    // Current MixinCamera + MixinFrustum.classifyBox.
    static int classifyCurrent(long minXl, long minYl, long minZl, long maxXl, long maxYl, long maxZl) {
        double minX = minXl - camX, minY = minYl - camY, minZ = minZl - camZ;
        double maxX = maxXl - camX, maxY = maxYl - camY, maxZ = maxZl - camZ;
        int result = INSIDE;
        float[][] f = frustum;
        for (int i = 0; i < 6; ++i) {
            float[] plane = f[i];
            double x0 = plane[0] * minX, x1 = plane[0] * maxX;
            double y0 = plane[1] * minY, y1 = plane[1] * maxY;
            double z0 = plane[2] * minZ, z1 = plane[2] * maxZ;
            double max = plane[3] + Math.max(x0, x1) + Math.max(y0, y1) + Math.max(z0, z1);
            if (max < 0.0) return OUTSIDE;
            double min = plane[3] + Math.min(x0, x1) + Math.min(y0, y1) + Math.min(z0, z1);
            if (min <= 0.0) result = PARTIAL;
        }
        return result;
    }

    static int classifyDoubleSel(long minXl, long minYl, long minZl, long maxXl, long maxYl, long maxZl) {
        double minX = minXl - originX, minY = minYl - originY, minZ = minZl - originZ;
        double maxX = maxXl - originX, maxY = maxYl - originY, maxZ = maxZl - originZ;
        int result = INSIDE;
        for (int i = 0; i < 6; ++i) {
            int b = i * 3;
            double nx = dn[b], ny = dn[b + 1], nz = dn[b + 2];
            double hx = sel[b] != 0 ? maxX : minX, lx = sel[b] != 0 ? minX : maxX;
            double hy = sel[b + 1] != 0 ? maxY : minY, ly = sel[b + 1] != 0 ? minY : maxY;
            double hz = sel[b + 2] != 0 ? maxZ : minZ, lz = sel[b + 2] != 0 ? minZ : maxZ;
            if (dd[i] + nx * hx + ny * hy + nz * hz < 0.0) return OUTSIDE;
            if (dd[i] + nx * lx + ny * ly + nz * lz <= 0.0) result = PARTIAL;
        }
        return result;
    }

    static int classifyIntSel(long minXl, long minYl, long minZl, long maxXl, long maxYl, long maxZl) {
        int minX = (int) (minXl - originX), minY = (int) (minYl - originY), minZ = (int) (minZl - originZ);
        int maxX = (int) (maxXl - originX), maxY = (int) (maxYl - originY), maxZ = (int) (maxZl - originZ);
        int result = INSIDE;
        for (int i = 0; i < 6; ++i) {
            int b = i * 3;
            int nx = in[b], ny = in[b + 1], nz = in[b + 2];
            int hx = sel[b] != 0 ? maxX : minX, lx = sel[b] != 0 ? minX : maxX;
            int hy = sel[b + 1] != 0 ? maxY : minY, ly = sel[b + 1] != 0 ? minY : maxY;
            int hz = sel[b + 2] != 0 ? maxZ : minZ, lz = sel[b + 2] != 0 ? minZ : maxZ;
            if (id[i] + nx * hx + ny * hy + nz * hz < 0) return OUTSIDE;
            if (id[i] + nx * lx + ny * ly + nz * lz <= 0) result = PARTIAL;
        }
        return result;
    }

    // Same as current, in float: camera-relative corners cast to float once.
    static int classifyFloat(long minXl, long minYl, long minZl, long maxXl, long maxYl, long maxZl) {
        float minX = (float) (minXl - camX), minY = (float) (minYl - camY), minZ = (float) (minZl - camZ);
        float maxX = (float) (maxXl - camX), maxY = (float) (maxYl - camY), maxZ = (float) (maxZl - camZ);
        int result = INSIDE;
        float[][] f = frustum;
        for (int i = 0; i < 6; ++i) {
            float[] plane = f[i];
            float x0 = plane[0] * minX, x1 = plane[0] * maxX;
            float y0 = plane[1] * minY, y1 = plane[1] * maxY;
            float z0 = plane[2] * minZ, z1 = plane[2] * maxZ;
            float max = plane[3] + Math.max(x0, x1) + Math.max(y0, y1) + Math.max(z0, z1);
            if (max < 0.0f) return OUTSIDE;
            float min = plane[3] + Math.min(x0, x1) + Math.min(y0, y1) + Math.min(z0, z1);
            if (min <= 0.0f) result = PARTIAL;
        }
        return result;
    }

    interface Classifier {
        int classify(long a, long b, long c, long d, long e, long f);
    }

    public static void main(String[] args) {
        Random r = new Random(7);
        int n = 8192;
        long[] bx = new long[n], by = new long[n], bz = new long[n];
        for (int i = 0; i < n; i++) {
            bx[i] = (long) Math.floor(camX / 64) * 64 + (r.nextInt(64) - 32) * 64L;
            by[i] = r.nextInt(2) * 64L;
            bz[i] = (long) Math.floor(camZ / 64) * 64 + (r.nextInt(64) - 32) * 64L;
        }
        // Each round draws new random planes, which changes the mix of outside, partial and inside.
        Random pr = new Random(3);
        Classifier[] cs = {FrustumBench::classifyCurrent, FrustumBench::classifyFloat, FrustumBench::classifyDoubleSel, FrustumBench::classifyIntSel};
        String[] names = {"double current", "float current", "double selected", "int32 selected"};
        for (int round = 0; round < 6; round++) {
            makePlanes(pr);
            for (int ci = 0; ci < cs.length; ci++) {
                Classifier c = cs[ci];
                int sink = 0;
                for (int w = 0; w < 200; w++) for (int i = 0; i < n; i++) sink += c.classify(bx[i], by[i], bz[i], bx[i] + 64, by[i] + 64, bz[i] + 64);
                long t0 = System.nanoTime();
                int reps = 2000;
                for (int w = 0; w < reps; w++) for (int i = 0; i < n; i++) sink += c.classify(bx[i], by[i], bz[i], bx[i] + 64, by[i] + 64, bz[i] + 64);
                long t1 = System.nanoTime();
                System.out.printf("round %d  %-16s %.2f ns/box  (sink %d)%n", round, names[ci], (t1 - t0) / (double) (reps * (long) n), sink);
            }
        }
        // Agreement check on the last planes.
        int diff = 0;
        for (int i = 0; i < n; i++) {
            int a = classifyCurrent(bx[i], by[i], bz[i], bx[i] + 64, by[i] + 64, bz[i] + 64);
            int b = classifyFloat(bx[i], by[i], bz[i], bx[i] + 64, by[i] + 64, bz[i] + 64);
            if (a != b) diff++;
        }
        System.out.println("float vs double disagreements: " + diff + " / " + n);
    }
}
