package io.github.qqmaterial3;

/**
 * sRGB <-> CIE L*a*b* / L*C*h helpers used to move QQ colours onto
 * Material 3 tonal palettes. A Material 3 tone is CIE L* (0..100), so
 * preserving the tone keeps the original light/dark contrast.
 */
final class ColorMath {
    private static final double EPS = 1e-4;
    private static final double XN = 0.95047;
    private static final double YN = 1.00000;
    private static final double ZN = 1.08883;
    private static final double DELTA = 6.0 / 29.0;

    private ColorMath() {
    }

    static double[] argbToLab(int argb) {
        double r = toLinear((argb >> 16) & 0xFF);
        double g = toLinear((argb >> 8) & 0xFF);
        double b = toLinear(argb & 0xFF);
        double x = 0.4124564 * r + 0.3575761 * g + 0.1804375 * b;
        double y = 0.2126729 * r + 0.7151522 * g + 0.0721750 * b;
        double z = 0.0193339 * r + 0.1191920 * g + 0.9503041 * b;
        double fx = f(x / XN);
        double fy = f(y / YN);
        double fz = f(z / ZN);
        double l = 116.0 * fy - 16.0;
        double a = 500.0 * (fx - fy);
        double bb = 200.0 * (fy - fz);
        return new double[]{l, a, bb};
    }

    static double[] argbToLch(int argb) {
        double[] lab = argbToLab(argb);
        double c = Math.hypot(lab[1], lab[2]);
        double h = Math.toDegrees(Math.atan2(lab[2], lab[1]));
        if (h < 0) {
            h += 360.0;
        }
        return new double[]{lab[0], c, h};
    }

    static double hueOf(int argb) {
        return argbToLch(argb)[2];
    }

    static double circularDistance(double h1, double h2) {
        double d = Math.abs(h1 - h2) % 360.0;
        return d > 180.0 ? 360.0 - d : d;
    }

    /** Converts L*C*h to ARGB, lowering chroma until the colour fits in sRGB. */
    static int lchToArgb(double l, double chroma, double hueDeg, int alpha) {
        double rad = Math.toRadians(hueDeg);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double[] rgb = labToLinearRgb(l, chroma * cos, chroma * sin);
        if (!inGamut(rgb)) {
            double lo = 0.0;
            double hi = chroma;
            for (int i = 0; i < 22; i++) {
                double mid = (lo + hi) * 0.5;
                double[] test = labToLinearRgb(l, mid * cos, mid * sin);
                if (inGamut(test)) {
                    lo = mid;
                } else {
                    hi = mid;
                }
            }
            rgb = labToLinearRgb(l, lo * cos, lo * sin);
        }
        return linearToArgb(rgb[0], rgb[1], rgb[2], alpha);
    }

    static int labToArgb(double l, double a, double b, int alpha) {
        double[] rgb = labToLinearRgb(l, a, b);
        return linearToArgb(rgb[0], rgb[1], rgb[2], alpha);
    }

    private static double[] labToLinearRgb(double l, double a, double b) {
        double fy = (l + 16.0) / 116.0;
        double fx = fy + a / 500.0;
        double fz = fy - b / 200.0;
        double x = XN * invF(fx);
        double y = YN * invF(fy);
        double z = ZN * invF(fz);
        double r = 3.2404542 * x - 1.5371385 * y - 0.4985314 * z;
        double g = -0.9692660 * x + 1.8760108 * y + 0.0415560 * z;
        double bl = 0.0556434 * x - 0.2040259 * y + 1.0572252 * z;
        return new double[]{r, g, bl};
    }

    private static int linearToArgb(double r, double g, double b, int alpha) {
        int rr = to8Bit(r);
        int gg = to8Bit(g);
        int bb = to8Bit(b);
        return ((alpha & 0xFF) << 24) | (rr << 16) | (gg << 8) | bb;
    }

    private static int to8Bit(double linear) {
        double v = toSrgb(linear);
        int i = (int) Math.round(v * 255.0);
        return i < 0 ? 0 : (i > 255 ? 255 : i);
    }

    private static boolean inGamut(double[] rgb) {
        return rgb[0] >= -EPS && rgb[0] <= 1.0 + EPS
                && rgb[1] >= -EPS && rgb[1] <= 1.0 + EPS
                && rgb[2] >= -EPS && rgb[2] <= 1.0 + EPS;
    }

    private static double f(double t) {
        return t > 0.008856451679035631
                ? Math.cbrt(t)
                : (t / (3.0 * DELTA * DELTA) + 4.0 / 29.0);
    }

    private static double invF(double t) {
        return t > DELTA
                ? t * t * t
                : 3.0 * DELTA * DELTA * (t - 4.0 / 29.0);
    }

    private static double toLinear(int channel) {
        double v = channel / 255.0;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static double toSrgb(double v) {
        if (v <= 0.0) {
            return 0.0;
        }
        if (v >= 1.0) {
            return 1.0;
        }
        return v <= 0.0031308 ? 12.92 * v : 1.055 * Math.pow(v, 1.0 / 2.4) - 0.055;
    }
}
