package io.github.qqmaterial3;

import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;

/**
 * Wraps a rounded background drawable and clips it with the maximum corner
 * radius (half the shorter side) for normal-sized controls such as chat
 * bubbles, buttons and search bars. Very tall surfaces (dialogs/pages) are
 * left un-clipped so they never turn into giant ellipses.
 */
final class CapsuleDrawable extends DrawableWrapper {
    private static final float MAX_FULL_CAPSULE_HEIGHT_DP = 240f;
    private final RectF rect = new RectF();
    private final Path path = new Path();

    CapsuleDrawable(Drawable wrapped) {
        super(wrapped);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        int width = bounds.width();
        int height = bounds.height();
        if (width <= 0 || height <= 0
                || height / Resources.getSystem().getDisplayMetrics().density
                > MAX_FULL_CAPSULE_HEIGHT_DP) {
            super.draw(canvas);
            return;
        }
        float radius = Math.min(width, height) * 0.5f;
        rect.set(bounds);
        path.reset();
        path.addRoundRect(rect, radius, radius, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(path);
        super.draw(canvas);
        canvas.restoreToCount(save);
    }
}
