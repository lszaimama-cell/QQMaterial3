package io.github.qqmaterial3;

import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RectShape;
import android.graphics.drawable.shapes.RoundRectShape;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/** Squares the rounded dialog cards/buttons used by QQ alerts and similar dialogs. */
final class DialogStyler {
    private static final String TAG = "[QQ-M3] ";
    private DialogStyler() {
    }

    static void install(final ClassLoader cl) {
        try {
            Class<?> dialogClass = XposedHelpers.findClass("android.app.Dialog", cl);
            XposedBridge.hookAllMethods(dialogClass, "show", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof Dialog)) {
                        return;
                    }
                    try {
                        Dialog dialog = (Dialog) param.thisObject;
                        Window window = dialog.getWindow();
                        if (window == null) {
                            return;
                        }
                        final View decor = window.getDecorView();
                        if (decor == null) {
                            return;
                        }
                        squareOnce(decor);
                        decor.post(() -> squareOnce(decor));
                        decor.postDelayed(() -> squareOnce(decor), 180L);
                        decor.postDelayed(() -> squareOnce(decor), 450L);
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + "dialog square failed: " + t);
                    }
                }
            });
            // Dialog-themed Activities and custom popups may not go through
            // Dialog#show; catch every added window that dims its background.
            try {
                Class<?> wmg = XposedHelpers.findClass("android.view.WindowManagerGlobal", cl);
                XposedBridge.hookAllMethods(wmg, "addView", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            View root = null;
                            WindowManager.LayoutParams lp = null;
                            for (Object arg : param.args) {
                                if (arg instanceof View && root == null) {
                                    root = (View) arg;
                                } else if (arg instanceof WindowManager.LayoutParams) {
                                    lp = (WindowManager.LayoutParams) arg;
                                }
                            }
                            if (root != null && lp != null
                                    && (lp.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0) {
                                watchDimWindow(root);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                });
            } catch (Throwable t) {
                XposedBridge.log(TAG + "skip WindowManagerGlobal#addView: " + t);
            }
            XposedBridge.log(TAG + "dialog corner hooks installed");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "skip Dialog#show: " + t);
        }
    }

    private static void watchDimWindow(final View root) {
        squareOnce(root);
        root.post(() -> squareOnce(root));
        root.postDelayed(() -> squareOnce(root), 120L);
        root.postDelayed(() -> squareOnce(root), 350L);
        try {
            root.addOnLayoutChangeListener((v, left, top, right, bottom,
                                           oldLeft, oldTop, oldRight, oldBottom) -> {
                if (isDimWindow(v)) {
                    squareTree(v);
                }
            });
        } catch (Throwable ignored) {
        }
    }

    /** True when the view lives in a window that dims everything behind it (dialogs/popups). */
    static boolean isDimWindow(View view) {
        if (view == null) {
            return false;
        }
        try {
            View root = view.getRootView();
            if (root == null) {
                return false;
            }
            ViewGroup.LayoutParams lp = root.getLayoutParams();
            if (lp instanceof WindowManager.LayoutParams) {
                return (((WindowManager.LayoutParams) lp).flags
                        & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * Called from the View.setBackground hook before the new background is
     * installed. Returns a replacement drawable when the dialog card/button
     * background must be squared.
     */
    static Drawable squareIncoming(View view, Drawable drawable) {
        if (view == null || drawable == null || !isDimWindow(view)) {
            return drawable;
        }
        try {
            if (drawable instanceof ShapeDrawable
                    && ((ShapeDrawable) drawable).getShape() instanceof RoundRectShape) {
                ShapeDrawable square = new ShapeDrawable(new RectShape());
                square.getPaint().set(((ShapeDrawable) drawable).getPaint());
                return square;
            }
            if (squareDrawable(drawable)) {
                return drawable;
            }
            if (drawable instanceof TintMaskDrawable) {
                return squareFlat(((TintMaskDrawable) drawable).tintColor());
            }
            if (isLargeCard(view)) {
                return squareFlat(Material3Palette.get().surfacePillColor());
            }
        } catch (Throwable ignored) {
        }
        return drawable;
    }

    private static GradientDrawable squareFlat(int color) {
        GradientDrawable square = new GradientDrawable();
        square.setShape(GradientDrawable.RECTANGLE);
        square.setCornerRadius(0f);
        square.setColor(color);
        return square;
    }

    /** Called when a background is set after the dialog is already attached. */
    static void onBackgroundSet(View view, Drawable drawable) {
        if (view == null || drawable == null || !isDimWindow(view)) {
            return;
        }
        squareBackground(view);
    }

    private static void squareOnce(View decor) {
        if (decor == null) {
            return;
        }
        squareTree(decor);
    }

    private static void squareTree(View view) {
        if (view == null) {
            return;
        }
        try {
            squareBackground(view);
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    squareTree(group.getChildAt(i));
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void squareBackground(View view) {
        Drawable drawable = view.getBackground();
        if (drawable == null || drawable instanceof ColorDrawable) {
            return;
        }
        try {
            if (drawable instanceof ShapeDrawable
                    && ((ShapeDrawable) drawable).getShape() instanceof RoundRectShape) {
                final ShapeDrawable square = new ShapeDrawable(new RectShape());
                square.getPaint().set(((ShapeDrawable) drawable).getPaint());
                ColorHooks.withoutMapping(() -> view.setBackground(square));
                return;
            }
            boolean tinted = drawable instanceof TintMaskDrawable;
            if ((!squareDrawable(drawable) && isLargeCard(view)) || (tinted && !squareDrawable(drawable))) {
                // Unknown skin drawable on a dialog card: replace it with a flat
                // square surface so its rounded mask disappears.
                int color = tinted
                        ? ((TintMaskDrawable) drawable).tintColor()
                        : Material3Palette.get().surfacePillColor();
                final GradientDrawable square = squareFlat(color);
                ColorHooks.withoutMapping(() -> view.setBackground(square));
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean squareDrawable(Drawable drawable) {
        if (drawable == null || drawable instanceof ColorDrawable) {
            return true;
        }
        try {
            if (drawable instanceof GradientDrawable) {
                GradientDrawable gradient = (GradientDrawable) drawable;
                gradient.mutate();
                gradient.setCornerRadius(0f);
                return true;
            }
            if (drawable instanceof LayerDrawable) {
                LayerDrawable layers = (LayerDrawable) drawable;
                boolean all = true;
                for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                    all &= squareDrawable(layers.getDrawable(i));
                }
                return all;
            }
            if (drawable instanceof DrawableWrapper) {
                return squareDrawable(((DrawableWrapper) drawable).getDrawable());
            }
            if (drawable instanceof ShapeDrawable
                    && ((ShapeDrawable) drawable).getShape() instanceof RoundRectShape) {
                return false; // caller needs view to replace it
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean isLargeCard(View view) {
        View root = view.getRootView();
        int w = view.getWidth();
        int h = view.getHeight();
        int rw = root != null ? root.getWidth() : 0;
        int rh = root != null ? root.getHeight() : 0;
        return w > 0 && h > 0 && rw > 0 && rh > 0
                && w >= rw * 0.45f && h >= rh * 0.12f;
    }
}
