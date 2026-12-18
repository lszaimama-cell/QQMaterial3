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
import android.view.ViewParent;
import android.view.Window;
import android.widget.TextView;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Squares the rounded dialog cards/buttons used by QQ alerts and similar dialogs.
 * Only actual Dialog windows or alert cards detected by their title are touched;
 * the main page window is never squared.
 */
final class DialogStyler {
    private static final String TAG = "[QQ-M3] ";
    private static final Map<View, Boolean> DIALOG_ROOTS =
            Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final String[] ALERT_TITLES = {
            "安全提醒", "安全提示", "风险提示", "温馨提示", "系统提示",
            "账号提醒", "重要提醒", "账号安全提醒"
    };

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
                        View decor = window.getDecorView();
                        if (decor != null) {
                            markDialogRoot(decor);
                        }
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + "dialog square failed: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(TAG + "skip Dialog#show: " + t);
        }
    }

    private static void markDialogRoot(final View root) {
        if (root == null || DIALOG_ROOTS.containsKey(root)) {
            return;
        }
        DIALOG_ROOTS.put(root, Boolean.TRUE);
        squareTree(root);
        root.post(() -> squareTree(root));
        root.postDelayed(() -> squareTree(root), 150L);
        root.postDelayed(() -> squareTree(root), 450L);
        try {
            root.addOnLayoutChangeListener((v, left, top, right, bottom,
                                           oldLeft, oldTop, oldRight, oldBottom) -> squareTree(v));
        } catch (Throwable ignored) {
        }
    }

    /** Detect QQ's in-window alert cards by their title text (e.g. 安全提醒). */
    static void onViewChanged(View view) {
        if (!(view instanceof TextView)) {
            return;
        }
        try {
            CharSequence text = ((TextView) view).getText();
            if (text == null) {
                return;
            }
            String title = text.toString().trim();
            if (title.isEmpty() || title.length() > 8) {
                return;
            }
            boolean alertTitle = false;
            for (String candidate : ALERT_TITLES) {
                if (candidate.equals(title)) {
                    alertTitle = true;
                    break;
                }
            }
            if (!alertTitle) {
                return;
            }
            final View card = findAlertCard(view);
            if (card != null && !DIALOG_ROOTS.containsKey(card)) {
                markDialogRoot(card);
            }
        } catch (Throwable ignored) {
        }
    }

    private static View findAlertCard(View titleView) {
        View root = titleView.getRootView();
        if (root == null) {
            return null;
        }
        int rootWidth = root.getWidth();
        int rootHeight = root.getHeight();
        if (rootWidth <= 0 || rootHeight <= 0) {
            return null;
        }
        View candidate = null;
        View current = titleView;
        for (int depth = 0; current != null && depth < 12; depth++) {
            if (current != root) {
                int width = current.getWidth();
                int height = current.getHeight();
                if (width > 0 && height > 0
                        && width >= rootWidth * 0.45f && height >= rootHeight * 0.10f
                        && width < rootWidth * 0.98f && height < rootHeight * 0.90f) {
                    candidate = current;
                }
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return candidate;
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
            if (isRoundRectShape(drawable)) {
                final ShapeDrawable square = new ShapeDrawable(new RectShape());
                square.getPaint().set(((ShapeDrawable) drawable).getPaint());
                ColorHooks.withoutMapping(() -> view.setBackground(square));
                return;
            }
            if (squareDrawable(drawable)) {
                return;
            }
            if (drawable instanceof TintMaskDrawable) {
                final GradientDrawable square = squareFlat(((TintMaskDrawable) drawable).tintColor());
                ColorHooks.withoutMapping(() -> view.setBackground(square));
                return;
            }
            if (isLargeCard(view)) {
                final GradientDrawable square = squareFlat(
                        Material3Palette.get().surfacePillColor());
                ColorHooks.withoutMapping(() -> view.setBackground(square));
            }
        } catch (Throwable ignored) {
        }
    }

    /** Called from the View.setBackground hook before a background is installed. */
    static Drawable squareIncoming(View view, Drawable drawable) {
        if (view == null || drawable == null || !isTrackedDialogView(view)) {
            return drawable;
        }
        try {
            if (isRoundRectShape(drawable)) {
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

    static void onBackgroundSet(View view, Drawable drawable) {
        if (view == null || !isTrackedDialogView(view)) {
            return;
        }
        squareBackground(view);
    }

    private static boolean isTrackedDialogView(View view) {
        View current = view;
        for (int depth = 0; current != null && depth < 20; depth++) {
            if (DIALOG_ROOTS.containsKey(current)) {
                return true;
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    private static boolean isRoundRectShape(Drawable drawable) {
        return drawable instanceof ShapeDrawable
                && ((ShapeDrawable) drawable).getShape() instanceof RoundRectShape;
    }

    private static GradientDrawable squareFlat(int color) {
        GradientDrawable square = new GradientDrawable();
        square.setShape(GradientDrawable.RECTANGLE);
        square.setCornerRadius(0f);
        square.setColor(color);
        return square;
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
            if (isRoundRectShape(drawable)) {
                return false;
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
                && w >= rw * 0.45f && h >= rh * 0.12f
                && w < rw * 0.98f && h < rh * 0.90f;
    }
}
