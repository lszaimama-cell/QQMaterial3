package io.github.qqmaterial3;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;

/**
 * Tints an arbitrary background drawable by drawing it into a layer and
 * filling the same shape with the target colour using SRC_IN. The original
 * alpha mask (rounded corners, transparency, texture shape) is preserved even
 * for QQ's custom skin drawables that ignore a plain ColorFilter.
 */
final class TintMaskDrawable extends DrawableWrapper {
    private final Paint paint = new Paint();

    TintMaskDrawable(Drawable wrapped, int color) {
        super(wrapped);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
    }

    int tintColor() {
        return paint.getColor();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.width() <= 0 || bounds.height() <= 0) {
            super.draw(canvas);
            return;
        }
        int save = canvas.saveLayer(bounds.left, bounds.top, bounds.right, bounds.bottom, null);
        super.draw(canvas);
        canvas.drawRect(bounds, paint);
        canvas.restoreToCount(save);
    }
}
