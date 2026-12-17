package io.github.qqmaterial3;

/**
 * A Material 3 tonal palette sampled by CIE L* tone (0..100).
 * Android 12+ exposes the Material You palettes as system colours; older
 * devices fall back to palettes generated from the seed hue.
 */
final class TonalPalette {
    private final double[] keyTones;
    private final int[] keys;
    private final double hue;
    private final double chroma;

    private TonalPalette(double[] keyTones, int[] keys, double hue, double chroma) {
        this.keyTones = keyTones;
        this.keys = keys;
        this.hue = hue;
        this.chroma = chroma;
    }

    static TonalPalette fromKeys(double[] tones, int[] keys) {
        if (tones == null || keys == null
                || tones.length < 2 || tones.length != keys.length) {
            return null;
        }
        return new TonalPalette(tones.clone(), keys.clone(), 0.0, 0.0);
    }

    static TonalPalette generated(double hue, double chroma) {
        return new TonalPalette(null, null, ((hue % 360.0) + 360.0) % 360.0, chroma);
    }

    double hue() {
        if (keys != null) {
            return ColorMath.hueOf(at(40.0));
        }
        return hue;
    }

    /** Colour at the given tone, interpolated in L*a*b* between sampled keys. */
    int at(double tone) {
        if (tone < 0.0) {
            tone = 0.0;
        }
        if (tone > 100.0) {
            tone = 100.0;
        }
        if (keys == null) {
            return ColorMath.lchToArgb(tone, chroma, hue, 0xFF);
        }
        int last = keys.length - 1;
        if (tone <= keyTones[0]) {
            return keys[0] | 0xFF000000;
        }
        if (tone >= keyTones[last]) {
            return keys[last] | 0xFF000000;
        }
        int lo = 0;
        while (lo < last - 1 && keyTones[lo + 1] < tone) {
            lo++;
        }
        double span = keyTones[lo + 1] - keyTones[lo];
        double t = (tone - keyTones[lo]) / span;
        if (t < 1e-6) {
            return keys[lo] | 0xFF000000;
        }
        double[] a = ColorMath.argbToLab(0xFF000000 | keys[lo]);
        double[] b = ColorMath.argbToLab(0xFF000000 | keys[lo + 1]);
        return ColorMath.labToArgb(
                a[0] + (b[0] - a[0]) * t,
                a[1] + (b[1] - a[1]) * t,
                a[2] + (b[2] - a[2]) * t,
                0xFF);
    }
}
