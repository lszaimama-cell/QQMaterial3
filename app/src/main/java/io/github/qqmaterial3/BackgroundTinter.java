package io.github.qqmaterial3;

import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.NinePatchDrawable;
import android.graphics.drawable.ShapeDrawable;

/**
 * Walks common background drawables and moves their solid colours onto the
 * background palette. Rounded shapes (guest chat bubbles) use the lighter
 * bubble palette; square page backgrounds use the normal tone-90 background.
 * Neutral light bitmap textures (QQ's main page top background) are tinted
 * with SRC_IN so the top bar also picks up the Monet background colour.
 */
final class BackgroundTinter {
    private BackgroundTinter() {
    }

    static void tintBackground(Drawable drawable) {
        tint(drawable, 0, isRoundedShape(drawable, 0));
    }

    static boolean isBubbleLike(Drawable drawable) {
        return isRoundedShape(drawable, 0);
    }

    /**
     * True for custom/unknown drawables (QQ skin drawables, StateListDrawable,
     * etc.) whose colours can't be changed in place and which should be
     * mask-tinted as a whole.
     */
    static boolean needsMaskTint(Drawable drawable) {
        return needsMaskTint(drawable, 0);
    }

    private static boolean needsMaskTint(Drawable drawable, int depth) {
        if (drawable == null || depth > 5 || drawable instanceof TintMaskDrawable
                || drawable instanceof CapsuleDrawable) {
            return false;
        }
        if (drawable instanceof ColorDrawable || drawable instanceof GradientDrawable
                || drawable instanceof ShapeDrawable || drawable instanceof BitmapDrawable) {
            return false;
        }
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                if (needsMaskTint(layers.getDrawable(i), depth + 1)) {
                    return true;
                }
            }
            return false;
        }
        if (drawable instanceof DrawableWrapper) {
            return needsMaskTint(((DrawableWrapper) drawable).getDrawable(), depth + 1);
        }
        return true;
    }

    static int backgroundTintColor() {
        boolean night = (Resources.getSystem().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return ColorHooks.mapBackgroundColor(night ? 0xFF000000 : 0xFFFFFFFF);
    }

    static void tintBubble(Drawable drawable) {
        tint(drawable, 0, true);
    }

    static boolean isRoundedShape(Drawable drawable) {
        return isRoundedShape(drawable, 0);
    }

    private static boolean isRoundedShape(Drawable drawable, int depth) {
        if (drawable == null || depth > 5 || drawable instanceof CapsuleDrawable) {
            return false;
        }
        if (drawable instanceof GradientDrawable) {
            GradientDrawable gradient = (GradientDrawable) drawable;
            if (gradient.getShape() != GradientDrawable.RECTANGLE) {
                return false;
            }
            if (gradient.getCornerRadius() > 0.01f) {
                return true;
            }
            float[] radii = gradient.getCornerRadii();
            if (radii != null) {
                for (float radius : radii) {
                    if (radius > 0.01f) {
                        return true;
                    }
                }
            }
            return false;
        }
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                if (isRoundedShape(layers.getDrawable(i), depth + 1)) {
                    return true;
                }
            }
            return false;
        }
        if (drawable instanceof DrawableWrapper) {
            return isRoundedShape(((DrawableWrapper) drawable).getDrawable(), depth + 1);
        }
        return false;
    }

    static boolean containsGradient(Drawable drawable) {
        return containsGradient(drawable, 0);
    }

    private static boolean containsGradient(Drawable drawable, int depth) {
        if (drawable == null || depth > 5) {
            return false;
        }
        if (drawable instanceof GradientDrawable) {
            return true;
        }
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                if (containsGradient(layers.getDrawable(i), depth + 1)) {
                    return true;
                }
            }
            return false;
        }
        if (drawable instanceof DrawableWrapper) {
            return containsGradient(((DrawableWrapper) drawable).getDrawable(), depth + 1);
        }
        return false;
    }

    private static void tint(Drawable drawable, int depth, boolean bubbleLike) {
        if (drawable == null || depth > 5 || drawable instanceof CapsuleDrawable) {
            return;
        }
        try {
            if (drawable instanceof ColorDrawable) {
                final ColorDrawable colorDrawable = (ColorDrawable) drawable;
                final int mapped = map(colorDrawable.getColor(), bubbleLike);
                ColorHooks.withoutMapping(() -> colorDrawable.setColor(mapped));
                return;
            }
            if (drawable instanceof GradientDrawable) {
                final GradientDrawable gradient = (GradientDrawable) drawable;
                int[] colors = gradient.getColors();
                if (colors != null && colors.length > 0) {
                    final int[] mapped = new int[colors.length];
                    for (int i = 0; i < colors.length; i++) {
                        mapped[i] = map(colors[i], bubbleLike);
                    }
                    ColorHooks.withoutMapping(() -> gradient.setColors(mapped));
                } else {
                    ColorStateList csl = gradient.getColor();
                    if (csl != null) {
                        final int mapped = map(csl.getDefaultColor(), bubbleLike);
                        ColorHooks.withoutMapping(() -> gradient.setColor(mapped));
                    }
                }
                return;
            }
            if (drawable instanceof ShapeDrawable) {
                final Paint paint = ((ShapeDrawable) drawable).getPaint();
                final int mapped = map(paint.getColor(), bubbleLike);
                ColorHooks.withoutMapping(() -> paint.setColor(mapped));
                return;
            }
            if (drawable instanceof LayerDrawable) {
                LayerDrawable layers = (LayerDrawable) drawable;
                for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                    tint(layers.getDrawable(i), depth + 1, bubbleLike);
                }
                return;
            }
            if (drawable instanceof DrawableWrapper) {
                tint(((DrawableWrapper) drawable).getDrawable(), depth + 1, bubbleLike);
                return;
            }
            // Neutral bitmap texture used as page/top-bar background (e.g. QQ's
            // bg_texture_theme_version2, a 10x10 #F5F5F5 tile). Tint it with
            // the background colour without touching coloured photos/bubbles.
            if (!bubbleLike && drawable instanceof BitmapDrawable) {
                tintNeutralBitmap(drawable);
            }
        } catch (Throwable ignored) {
            // Leave exotic/custom QQ drawables untouched rather than risk a crash.
        }
    }

    private static void tintNeutralBitmap(Drawable drawable) {
        Bitmap bitmap = null;
        bitmap = ((BitmapDrawable) drawable).getBitmap();
        if (bitmap == null || bitmap.isRecycled()) {
            return;
        }
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        boolean sawOpaque = false;
        boolean lightNeutral = true;
        boolean darkNeutral = true;
        int stepX = Math.max(1, width / 8);
        int stepY = Math.max(1, height / 8);
        for (int y = 0; y < height; y += stepY) {
            for (int x = 0; x < width; x += stepX) {
                int color = bitmap.getPixel(x, y);
                int alpha = color >>> 24;
                if (alpha < 200) {
                    continue;
                }
                sawOpaque = true;
                int r = (color >> 16) & 0xFF;
                int g = (color >> 8) & 0xFF;
                int b = color & 0xFF;
                int max = Math.max(r, Math.max(g, b));
                int min = Math.min(r, Math.min(g, b));
                if (min < 180 || max - min > 25) {
                    lightNeutral = false;
                }
                if (max > 90 || max - min > 25) {
                    darkNeutral = false;
                }
            }
        }
        if (!sawOpaque || (!lightNeutral && !darkNeutral)) {
            return;
        }
        boolean night = (Resources.getSystem().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int tint = ColorHooks.mapBackgroundColor(night ? 0xFF000000 : 0xFFFFFFFF);
        drawable.setColorFilter(new PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN));
    }

    private static int map(int color, boolean bubbleLike) {
        return bubbleLike ? ColorHooks.mapBubbleBackgroundColor(color)
                : ColorHooks.mapBackgroundColor(color);
    }
}
