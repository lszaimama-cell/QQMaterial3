package io.github.qqmaterial3;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Remembers which drawables came from QQ's AIO bubble skin
 * (AIOBubbleSkinInfo getters). This lets us round the real chat bubbles
 * without also turning every other rounded panel/button into a pill.
 */
final class BubbleDrawableRegistry {
    private static final Map<Drawable, Boolean> BUBBLE_DRAWABLES =
            Collections.synchronizedMap(new WeakHashMap<Drawable, Boolean>());
    private static final Map<Drawable.ConstantState, Boolean> BUBBLE_STATES =
            Collections.synchronizedMap(new WeakHashMap<Drawable.ConstantState, Boolean>());
    private static final Map<GradientDrawable, Boolean> BUBBLE_GRADIENTS =
            Collections.synchronizedMap(new WeakHashMap<GradientDrawable, Boolean>());
    private static final Map<Drawable.ConstantState, Boolean> BUBBLE_GRADIENT_STATES =
            Collections.synchronizedMap(new WeakHashMap<Drawable.ConstantState, Boolean>());

    private BubbleDrawableRegistry() {
    }

    static void mark(Drawable drawable) {
        mark(drawable, 0);
    }

    private static void mark(Drawable drawable, int depth) {
        if (drawable == null || depth > 5) {
            return;
        }
        BUBBLE_DRAWABLES.put(drawable, Boolean.TRUE);
        markState(BUBBLE_STATES, drawable);
        if (drawable instanceof GradientDrawable) {
            BUBBLE_GRADIENTS.put((GradientDrawable) drawable, Boolean.TRUE);
            markState(BUBBLE_GRADIENT_STATES, drawable);
            return;
        }
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                mark(layers.getDrawable(i), depth + 1);
            }
            return;
        }
        if (drawable instanceof DrawableWrapper) {
            mark(((DrawableWrapper) drawable).getDrawable(), depth + 1);
        }
    }

    private static void markState(Map<Drawable.ConstantState, Boolean> map, Drawable drawable) {
        try {
            Drawable.ConstantState state = drawable.getConstantState();
            if (state != null) {
                map.put(state, Boolean.TRUE);
            }
        } catch (Throwable ignored) {
            // Some custom drawables throw from getConstantState().
        }
    }

    static boolean isBubble(Drawable drawable) {
        return isBubble(drawable, 0);
    }

    private static boolean isBubble(Drawable drawable, int depth) {
        if (drawable == null || depth > 5) {
            return false;
        }
        if (BUBBLE_DRAWABLES.containsKey(drawable)) {
            return true;
        }
        try {
            Drawable.ConstantState state = drawable.getConstantState();
            if (state != null && BUBBLE_STATES.containsKey(state)) {
                return true;
            }
        } catch (Throwable ignored) {
            // ignore
        }
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                if (isBubble(layers.getDrawable(i), depth + 1)) {
                    return true;
                }
            }
        } else if (drawable instanceof DrawableWrapper) {
            return isBubble(((DrawableWrapper) drawable).getDrawable(), depth + 1);
        }
        return false;
    }

    static boolean isBubbleGradient(GradientDrawable gradient) {
        if (gradient == null) {
            return false;
        }
        if (BUBBLE_GRADIENTS.containsKey(gradient)) {
            return true;
        }
        try {
            Drawable.ConstantState state = gradient.getConstantState();
            return state != null && BUBBLE_GRADIENT_STATES.containsKey(state);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
