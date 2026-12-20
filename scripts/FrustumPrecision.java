import java.util.Random;

/**
 * Replicates vanilla Frustum.calculateFrustum in float (as the game does) and in double, for random
 * camera orientations, and reports how far each float plane is from the exact one.
 * Usage: java scripts/FrustumPrecision.java <far> [fov]
 */
public class FrustumPrecision {
    // Column-major 4x4, as GL stores it.
    static double[] perspective(double fovy, double aspect, double n, double f, boolean asFloat) {
        double[] m = new double[16];
        if (asFloat) {
            // LWJGL 2 GLU.gluPerspective: all float.
            float radians = (float) (fovy / 2 * (float) Math.PI / 180);
            float deltaZ = (float) f - (float) n;
            float sine = (float) Math.sin(radians);
            float cot = (float) Math.cos(radians) / sine;
            m[0] = cot / (float) aspect;
            m[5] = cot;
            m[10] = -((float) f + (float) n) / deltaZ;
            m[11] = -1;
            m[14] = -2 * (float) n * (float) f / deltaZ;
        } else {
            double r = fovy / 2 * Math.PI / 180;
            double cot = Math.cos(r) / Math.sin(r);
            m[0] = cot / aspect;
            m[5] = cot;
            m[10] = -(f + n) / (f - n);
            m[11] = -1;
            m[14] = -2 * n * f / (f - n);
        }
        return m;
    }

    static double[] mul(double[] a, double[] b, boolean asFloat) {
        double[] r = new double[16];
        for (int c = 0; c < 4; c++) {
            for (int row = 0; row < 4; row++) {
                if (asFloat) {
                    float s = 0;
                    for (int k = 0; k < 4; k++) s += (float) a[k * 4 + row] * (float) b[c * 4 + k];
                    r[c * 4 + row] = s;
                } else {
                    double s = 0;
                    for (int k = 0; k < 4; k++) s += a[k * 4 + row] * b[c * 4 + k];
                    r[c * 4 + row] = s;
                }
            }
        }
        return r;
    }

    static double[] ident() {
        double[] m = new double[16];
        m[0] = m[5] = m[10] = m[15] = 1;
        return m;
    }

    static double[] translate(double x, double y, double z) {
        double[] m = ident();
        m[12] = x;
        m[13] = y;
        m[14] = z;
        return m;
    }

    static double[] rotate(double deg, double x, double y, double z, boolean asFloat) {
        double a = deg * Math.PI / 180;
        double c = Math.cos(a), s = Math.sin(a);
        if (asFloat) {
            c = (float) c;
            s = (float) s;
        }
        double[] m = ident();
        double t = 1 - c;
        m[0] = x * x * t + c;
        m[1] = y * x * t + z * s;
        m[2] = x * z * t - y * s;
        m[4] = x * y * t - z * s;
        m[5] = y * y * t + c;
        m[6] = y * z * t + x * s;
        m[8] = x * z * t + y * s;
        m[9] = y * z * t - x * s;
        m[10] = z * z * t + c;
        if (asFloat) for (int i = 0; i < 16; i++) m[i] = (float) m[i];
        return m;
    }

    /** vanilla calculateFrustum, in float or double. Returns planes[6][4]. */
    static double[][] planes(double[] proj, double[] modl, boolean asFloat) {
        double[] clip = new double[16];
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 4; j++) {
                if (asFloat) {
                    float s = (float) modl[i * 4] * (float) proj[j]
                        + (float) modl[i * 4 + 1] * (float) proj[4 + j]
                        + (float) modl[i * 4 + 2] * (float) proj[8 + j]
                        + (float) modl[i * 4 + 3] * (float) proj[12 + j];
                    clip[i * 4 + j] = s;
                } else {
                    clip[i * 4 + j] = modl[i * 4] * proj[j] + modl[i * 4 + 1] * proj[4 + j]
                        + modl[i * 4 + 2] * proj[8 + j] + modl[i * 4 + 3] * proj[12 + j];
                }
            }
        }
        int[][] spec = {{0, -1}, {0, 1}, {1, 1}, {1, -1}, {2, -1}, {2, 1}};
        double[][] p = new double[6][4];
        for (int k = 0; k < 6; k++) {
            int col = spec[k][0];
            int sign = spec[k][1];
            for (int r = 0; r < 4; r++) {
                if (asFloat) p[k][r] = (float) clip[r * 4 + 3] + sign * (float) clip[r * 4 + col];
                else p[k][r] = clip[r * 4 + 3] + sign * clip[r * 4 + col];
                if (asFloat) p[k][r] = (float) p[k][r];
            }
            if (asFloat) {
                float len = (float) Math.sqrt((float) (p[k][0] * p[k][0] + p[k][1] * p[k][1] + p[k][2] * p[k][2]));
                for (int r = 0; r < 4; r++) p[k][r] = (float) p[k][r] / len;
            } else {
                double len = Math.sqrt(p[k][0] * p[k][0] + p[k][1] * p[k][1] + p[k][2] * p[k][2]);
                for (int r = 0; r < 4; r++) p[k][r] /= len;
            }
        }
        return p;
    }

    static double[][] build(double far, double fov, double pitch, double yaw, boolean asFloat) {
        double[] proj = perspective(fov, 16.0 / 10.0, 0.05, far, asFloat);
        double[] m = translate(0, 0, -0.1);
        m = mul(m, rotate(pitch, 1, 0, 0, asFloat), asFloat);
        m = mul(m, rotate(yaw + 180, 0, 1, 0, asFloat), asFloat);
        m = mul(m, translate(0, 0.12, 0), asFloat);
        return planes(proj, m, asFloat);
    }

    public static void main(String[] args) {
        double far = Double.parseDouble(args[0]);
        double fov = args.length > 1 ? Double.parseDouble(args[1]) : 70;
        String[] names = {"right", "left", "bottom", "top", "far", "near"};
        double[] maxTilt = new double[6];
        double[] maxErrAtFar = new double[6];
        Random rnd = new Random(1);
        for (int it = 0; it < 200_000; it++) {
            double pitch = rnd.nextDouble() * 180 - 90;
            double yaw = rnd.nextDouble() * 360;
            double[][] pf = build(far, fov, pitch, yaw, true);
            double[][] pd = build(far, fov, pitch, yaw, false);
            for (int k = 0; k < 6; k++) {
                double dn = Math.sqrt(sq(pf[k][0] - pd[k][0]) + sq(pf[k][1] - pd[k][1]) + sq(pf[k][2] - pd[k][2]));
                maxTilt[k] = Math.max(maxTilt[k], dn);
                // Bound on |float - exact| signed distance anywhere within `far` of the camera.
                maxErrAtFar[k] = Math.max(maxErrAtFar[k], dn * far + Math.abs(pf[k][3] - pd[k][3]));
            }
        }
        System.out.printf("far=%.1f fov=%.0f%n", far, fov);
        for (int k = 0; k < 6; k++) {
            System.out.printf("  %-6s normal error %.2e   max distance error within far: %.4f blocks%n",
                names[k], maxTilt[k], maxErrAtFar[k]);
        }
    }

    static double sq(double v) {
        return v * v;
    }
}
