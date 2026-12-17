package io.github.qqmaterial3;

import android.content.res.Configuration;
import android.content.res.Resources;

import java.util.concurrent.atomic.AtomicLongArray;

/**
 * Builds the Material 3 tonal palettes (Material You on Android 12+) and
 * remaps arbitrary ARGB colours onto them while preserving their CIE L*
 * tone and alpha.
 */
final class Material3Palette {
    private static final int DEFAULT_SEED = 0xFF6750A4; // Material 3 baseline purple
    private static final int DEFAULT_ERROR = 0xFFB3261E;
    private static final int CACHE_SIZE = 8192;
    private static volatile Material3Palette instance;

    private final TonalPalette primary;
    private final TonalPalette neutral;
    private final TonalPalette neutralVariant;
    private final TonalPalette error;
    private final double errorHue;
    private boolean dynamic;
    private final AtomicLongArray cache = new AtomicLongArray(CACHE_SIZE);
    private final AtomicLongArray backgroundCache = new AtomicLongArray(CACHE_SIZE);
    private final AtomicLongArray bubbleCache = new AtomicLongArray(CACHE_SIZE);

    private Material3Palette(TonalPalette primary, TonalPalette neutral,
                             TonalPalette neutralVariant, TonalPalette error) {
        this.primary = primary;
        this.neutral = neutral;
        this.neutralVariant = neutralVariant;
        this.error = error;
        this.errorHue = error.hue();
    }

    static Material3Palette get() {
        Material3Palette p = instance;
        if (p == null) {
            synchronized (Material3Palette.class) {
                p = instance;
                if (p == null) {
                    p = build(Resources.getSystem());
                    instance = p;
                }
            }
        }
        return p;
    }

    /** Rebuilds the palette from an application's resources (may carry dynamic colour overlays). */
    static void refresh(Resources res) {
        synchronized (Material3Palette.class) {
            instance = build(res);
        }
    }

    private static Material3Palette build(Resources res) {
        TonalPalette accent1 = readSystemPalette(res, "accent1");
        TonalPalette neutral1 = readSystemPalette(res, "neutral1");
        TonalPalette neutral2 = readSystemPalette(res, "neutral2");
        boolean dynamic = accent1 != null && neutral1 != null && neutral2 != null;

        double seedHue = accent1 != null ? accent1.hue() : ColorMath.hueOf(DEFAULT_SEED);

        if (accent1 == null) {
            accent1 = TonalPalette.generated(seedHue, 48.0);
        }
        if (neutral1 == null) {
            neutral1 = TonalPalette.generated(seedHue, 4.0);
        }
        if (neutral2 == null) {
            neutral2 = TonalPalette.generated(seedHue, 8.0);
        }
        TonalPalette error = TonalPalette.generated(ColorMath.hueOf(DEFAULT_ERROR), 72.0);
        Material3Palette palette = new Material3Palette(accent1, neutral1, neutral2, error);
        palette.dynamic = dynamic;
        return palette;
    }

    boolean isDynamic() {
        return dynamic;
    }


    int bottomOuterColor() {
        boolean night = (Resources.getSystem().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return primary.at(night ? 14.0 : 98.0) | 0xFF000000;
    }

    int bottomTrackColor() {
        boolean night = (Resources.getSystem().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return primary.at(night ? 25.0 : 90.0) | 0xFF000000;
    }

    int bottomSelectedColor() {
        boolean night = (Resources.getSystem().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return primary.at(night ? 80.0 : 40.0) | 0xFF000000;
    }

    int bottomOnSelectedColor() {
        boolean night = (Resources.getSystem().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return night ? (primary.at(20.0) | 0xFF000000) : 0xFFFFFFFF;
    }

    /** Pill colour for the floating bottom bar: light container in day, dark in night. */
    int surfacePillColor() {
        boolean night = (Resources.getSystem().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return primary.at(night ? 30.0 : 94.0) | 0xFF000000;
    }

    private static TonalPalette readSystemPalette(Resources res, String family) {
        // Android 12+ ships Material You palettes as system_<family>_<suffix>,
        // where tone = 100 - suffix / 10 (suffix 0 is white/tone 100, 1000 is
        // black/tone 0). Convert them to ascending tone order.
        int[] suffixes = {0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000};
        int count = suffixes.length;
        double[] tones = new double[count];
        int[] keys = new int[count];
        for (int i = 0; i < count; i++) {
            int suffix = suffixes[i];
            int id = res.getIdentifier("system_" + family + "_" + suffix, "color", "android");
            if (id == 0) {
                return null;
            }
            try {
                int toneIndex = count - 1 - i;
                tones[toneIndex] = 100.0 - suffix / 10.0;
                keys[toneIndex] = res.getColor(id, null);
            } catch (Throwable t) {
                return null;
            }
        }
        return TonalPalette.fromKeys(tones, keys);
    }

    /** Remaps a foreground/accent colour while keeping its alpha channel. */
    int map(int argb) {
        return mapCached(argb, 0);
    }

    /**
     * Remaps a background colour. Light neutral surfaces/backgrounds become the
     * theme's primary-container tint (tone 90) and dark ones tone 20, so page and
     * bubble backgrounds visibly show the Monet palette instead of staying white.
     */
    int mapBackground(int argb) {
        return mapCached(argb, 1);
    }

    /**
     * Remaps a chat-bubble background. Light neutral bubbles (e.g. QQ's white
     * guest bubble) become a lighter tint of the host bubble's primary tone so
     * "the other person" stays visibly distinct from the page background.
     */
    int mapBubbleBackground(int argb) {
        return mapCached(argb, 2);
    }

    private int mapCached(int argb, int mode) {
        int alpha = argb >>> 24;
        if (alpha == 0) {
            return argb;
        }
        int rgb = argb & 0x00FFFFFF;
        int slot = ((rgb * 0x9E3779B1) >>> 16) & (CACHE_SIZE - 1);
        AtomicLongArray target = mode == 2 ? bubbleCache : (mode == 1 ? backgroundCache : cache);
        long packed = target.get(slot);
        if ((int) (packed >>> 32) == rgb + 1) {
            return (alpha << 24) | (int) packed;
        }
        int mapped;
        if (mode == 2) {
            mapped = mapBubbleBackgroundRgb(rgb);
        } else if (mode == 1) {
            mapped = mapBackgroundRgb(rgb);
        } else {
            mapped = mapRgb(rgb);
        }
        mapped &= 0x00FFFFFF;
        target.set(slot, ((rgb + 1L) << 32) | (mapped & 0xFFFFFFFFL));
        return (alpha << 24) | mapped;
    }

    private int mapBubbleBackgroundRgb(int rgb) {
        double[] lch = ColorMath.argbToLch(0xFF000000 | rgb);
        double tone = lch[0];
        double chroma = lch[1];
        double hue = lch[2];
        boolean isError = chroma >= 20.0
                && ColorMath.circularDistance(hue, errorHue) < 25.0;
        if (tone >= 78.0) {
            TonalPalette p = isError ? error : primary;
            // Lighter than the host (tone ~60-70) bubble, distinct from the
            // tone-90 page background.
            return p.at(82.0) & 0x00FFFFFF;
        }
        if (tone <= 25.0) {
            TonalPalette p = isError ? error : primary;
            return p.at(32.0) & 0x00FFFFFF;
        }
        return mapRgb(rgb);
    }

    private int mapBackgroundRgb(int rgb) {
        double[] lch = ColorMath.argbToLch(0xFF000000 | rgb);
        double tone = lch[0];
        double chroma = lch[1];
        double hue = lch[2];
        boolean isError = chroma >= 20.0
                && ColorMath.circularDistance(hue, errorHue) < 25.0;
        if (tone >= 80.0) {
            TonalPalette p = isError ? error : primary;
            return p.at(90.0) & 0x00FFFFFF;
        }
        if (tone <= 25.0) {
            TonalPalette p = isError ? error : primary;
            return p.at(20.0) & 0x00FFFFFF;
        }
        return mapRgb(rgb);
    }

    private int mapRgb(int rgb) {
        double[] lch = ColorMath.argbToLch(0xFF000000 | rgb);
        double tone = lch[0];
        double chroma = lch[1];
        double hue = lch[2];

        TonalPalette palette;
        if (chroma < 2.0) {
            palette = neutral;
            // Pure white / black become M3 tonal surfaces instead of hard extremes.
            if (tone > 99.0) {
                tone = 98.0;
            } else if (tone < 4.0) {
                tone = 6.0;
            }
        } else if (chroma < 4.0) {
            palette = neutralVariant;
        } else if (chroma >= 20.0 && ColorMath.circularDistance(hue, errorHue) < 25.0) {
            palette = error;
        } else {
            // Every chromatic colour follows the dynamic primary hue (Monet style).
            // QQ's very pale blue bubbles used to fall into neutral-variant and look grey.
            palette = primary;
            // Light tinted backgrounds snap to the M3 tone-90 container level so they
            // read as a theme tint (e.g. pale purple) rather than near-white grey.
            if (tone > 88.0) {
                tone = 90.0;
            }
        }
        return palette.at(tone) & 0x00FFFFFF;
    }
}
