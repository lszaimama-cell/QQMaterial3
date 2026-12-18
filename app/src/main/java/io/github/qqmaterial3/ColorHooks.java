package io.github.qqmaterial3;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Locale;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Installs colour-pipeline hooks inside QQ.
 *
 * Foreground/accent colours (Paint, Canvas, text, resource colours) follow the
 * dynamic primary hue. Background drawables get a stronger tone-90 / tone-20
 * tint so pages and bubbles visibly carry the Monet colour.
 *
 * Chat bubbles in QQ NT are background drawables applied to plain container
 * views from BaseMixContentComponent.L2(...) / TextMsgContent.o(...), so those
 * methods temporarily mark the "bubble context" and the View.setBackground hook
 * wraps the drawable in CapsuleDrawable to clip it into a pill.
 */
final class ColorHooks {
    private static final String TAG = "[QQ-M3] ";
    private static boolean installed;
    private static final ThreadLocal<Boolean> SUSPEND_MAPPING = new ThreadLocal<>();
    private static final ThreadLocal<Integer> BUBBLE_DEPTH = new ThreadLocal<>();

    private ColorHooks() {
    }

    static synchronized void install(ClassLoader cl) {
        if (installed) {
            return;
        }
        installed = true;
        // Build the palette before any hook is active so palette construction
        // never observes its own colour transforms.
        Material3Palette.get();

        // --- android.graphics.Color ---
        hookMethod(cl, "android.graphics.Color", "parseColor", String.class, MAP_RETURN);
        hookMethod(cl, "android.graphics.Color", "rgb",
                int.class, int.class, int.class, MAP_RETURN);
        hookMethod(cl, "android.graphics.Color", "argb",
                int.class, int.class, int.class, int.class, MAP_RETURN);

        // --- android.graphics.Paint ---
        hookMethod(cl, "android.graphics.Paint", "setColor", int.class, MAP_INT_ARG);
        hookMethod(cl, "android.graphics.Paint", "setARGB",
                int.class, int.class, int.class, int.class, MAP_ARGB_CHANNELS);

        // --- android.graphics.Canvas ---
        hookMethod(cl, "android.graphics.Canvas", "drawColor", int.class, MAP_BG_INT_ARG);
        hookMethod(cl, "android.graphics.Canvas", "drawColor",
                int.class, PorterDuff.Mode.class, MAP_BG_INT_ARG);
        hookMethod(cl, "android.graphics.Canvas", "drawRGB",
                int.class, int.class, int.class, MAP_RGB_CHANNELS);
        hookMethod(cl, "android.graphics.Canvas", "drawARGB",
                int.class, int.class, int.class, int.class, MAP_ARGB_CHANNELS);
        hookAll(cl, "android.graphics.Canvas", "drawRect", SHAPE_BACKGROUND_HOOK);
        hookAll(cl, "android.graphics.Canvas", "drawRoundRect", SHAPE_BACKGROUND_HOOK);
        hookAll(cl, "android.graphics.Canvas", "drawPaint", FILL_BACKGROUND_HOOK);

        // --- newer API colour overloads that bypass the int hooks ---
        if (Build.VERSION.SDK_INT >= 26) {
            hookMethod(cl, "android.graphics.Paint", "setColor", long.class, MAP_LONG_ARG);
            hookMethod(cl, "android.graphics.Canvas", "drawColor", long.class, MAP_BG_LONG_ARG);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                Class<?> blendMode = Class.forName("android.graphics.BlendMode");
                hookMethod(cl, "android.graphics.Canvas", "drawColor",
                        int.class, blendMode, MAP_BG_INT_ARG);
                hookMethod(cl, "android.graphics.Canvas", "drawColor",
                        long.class, blendMode, MAP_BG_LONG_ARG);
            } catch (Throwable t) {
                XposedBridge.log(TAG + "skip BlendMode hooks: " + t);
            }
        }
        // Hardware-accelerated custom views/Compose record into RecordingCanvas,
        // which overrides Canvas.drawRect/drawRoundRect/drawColor.
        hookAll(cl, "android.graphics.RecordingCanvas", "drawRect", SHAPE_BACKGROUND_HOOK);
        hookAll(cl, "android.graphics.RecordingCanvas", "drawRoundRect", SHAPE_BACKGROUND_HOOK);
        hookAll(cl, "android.graphics.RecordingCanvas", "drawPaint", FILL_BACKGROUND_HOOK);
        hookAll(cl, "android.graphics.RecordingCanvas", "drawColor", BG_COLOR_OVERLOAD_HOOK);

        // --- resource lookups ---
        hookMethod(cl, "android.content.res.Resources", "getColor", int.class, MAP_RETURN);
        hookMethod(cl, "android.content.res.Resources", "getColor",
                int.class, Resources.Theme.class, MAP_RETURN);
        hookMethod(cl, "android.content.res.TypedArray", "getColor",
                int.class, int.class, MAP_RETURN);

        // --- ColorStateList (covers resource-defined selectors on read) ---
        hookMethod(cl, "android.content.res.ColorStateList", "valueOf", int.class, MAP_INT_ARG);
        hookMethod(cl, "android.content.res.ColorStateList", "getColorForState",
                int[].class, int.class, MAP_RETURN);
        hookMethod(cl, "android.content.res.ColorStateList", "getDefaultColor", MAP_RETURN);

        // --- Drawables (background colours get the stronger background mapping) ---
        hookAll(cl, "android.graphics.drawable.GradientDrawable", "setColor",
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args.length < 1) {
                            return;
                        }
                        Object arg = param.args[0];
                        if (arg instanceof Integer) {
                            param.args[0] = mapBackgroundColor((Integer) arg);
                        } else if (arg instanceof ColorStateList) {
                            ColorStateList csl = (ColorStateList) arg;
                            if (!csl.isStateful()) {
                                param.args[0] = ColorStateList.valueOf(
                                        mapBackgroundColor(csl.getDefaultColor()));
                            }
                        }
                    }
                });
        hookAll(cl, "android.graphics.drawable.GradientDrawable", "setColors",
                MAP_BG_FIRST_INT_ARRAY_ARG);
        hookAll(cl, "android.graphics.drawable.GradientDrawable", "setStroke",
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args.length >= 2 && param.args[1] instanceof Integer) {
                            param.args[1] = mapBackgroundColor((Integer) param.args[1]);
                        }
                    }
                });
        hookAllConstructors(cl, "android.graphics.drawable.ColorDrawable",
                MAP_BG_FIRST_INT_ARG);
        hookAll(cl, "android.graphics.drawable.ColorDrawable", "setColor",
                MAP_BG_FIRST_INT_ARG);
        hookMethod(cl, "android.graphics.drawable.Drawable", "setTint", int.class, MAP_INT_ARG);
        hookAll(cl, "android.graphics.drawable.Drawable", "setColorFilter",
                MAP_FIRST_INT_ARG);

        // --- Views ---
        hookMethod(cl, "android.view.View", "setBackgroundColor",
                int.class, MAP_BG_INT_ARG);
        hookMethod(cl, "android.view.View", "setBackground", Drawable.class,
                BACKGROUND_HOOK);
        hookMethod(cl, "android.view.View", "setBackgroundDrawable", Drawable.class,
                BACKGROUND_HOOK);
        hookMethod(cl, "android.view.View", "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.thisObject instanceof View) {
                    View v = (View) param.thisObject;
                    BottomBarStyler.styleIfNeeded(v);
                    BottomBarStyler.styleButtonIfNeeded(v);
                    BottomBarStyler.styleSendIfNeeded(v);
                    DialogStyler.onViewChanged(v);
                }
            }
        });
        hookMethod(cl, "android.view.View", "setSelected", boolean.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.thisObject instanceof View) {
                    BottomBarStyler.onSelectionMaybe((View) param.thisObject);
                }
            }
        });
        hookMethod(cl, "android.view.View", "setVisibility", int.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.thisObject instanceof View) {
                    BottomBarStyler.onVisibilityMaybe((View) param.thisObject);
                }
            }
        });
        hookAll(cl, "android.widget.TextView", "setText", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.thisObject instanceof View) {
                    BottomBarStyler.styleButtonIfNeeded((View) param.thisObject);
                    DialogStyler.onViewChanged((View) param.thisObject);
                }
            }
        });
        hookAll(cl, "android.widget.TextView", "setTextColor", MAP_FIRST_INT_ARG);
        hookAll(cl, "android.widget.TextView", "setHintTextColor", MAP_FIRST_INT_ARG);
        hookAll(cl, "android.widget.TextView", "setLinkTextColor", MAP_FIRST_INT_ARG);
        hookMethod(cl, "android.widget.TextView", "setHighlightColor", int.class, MAP_INT_ARG);
        hookAll(cl, "android.widget.ImageView", "setColorFilter", MAP_FIRST_INT_ARG);

        // --- Window / system bars ---
        hookMethod(cl, "com.android.internal.policy.PhoneWindow",
                "setStatusBarColor", int.class, MAP_INT_ARG);
        hookMethod(cl, "com.android.internal.policy.PhoneWindow",
                "setNavigationBarColor", int.class, MAP_INT_ARG);
        hookMethod(cl, "com.android.internal.policy.PhoneWindow",
                "setBackgroundDrawable", Drawable.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args.length >= 1 && param.args[0] instanceof Drawable) {
                            Drawable d = (Drawable) param.args[0];
                            BackgroundTinter.tintBackground(d);
                            if (!BackgroundTinter.isBubbleLike(d)
                                    && BackgroundTinter.needsMaskTint(d)) {
                                param.args[0] = new TintMaskDrawable(
                                        d, BackgroundTinter.backgroundTintColor());
                            }
                        }
                    }
                });

        PageFadeStyler.install(cl);
        DialogStyler.install(cl);

        XposedBridge.log(TAG + "colour hooks installed");
    }

    private static void hookBubbleSkinGetters(ClassLoader cl) {
        String outerName =
                "com.tencent.mobileqq.aio.msglist.holder.skin.AIOBubbleSkinInfo";
        try {
            Class<?> outer = XposedHelpers.findClass(outerName, cl);
            ArrayList<Class<?>> classes = new ArrayList<>();
            classes.add(outer);
            try {
                for (Class<?> c : outer.getDeclaredClasses()) {
                    if (!classes.contains(c)) {
                        classes.add(c);
                    }
                }
            } catch (Throwable ignored) {
                // Some inner classes may fail to resolve; known names are tried below.
            }
            for (String suffix : new String[]{"$b", "$c", "$a", "$BackgroundImageInfo"}) {
                try {
                    Class<?> c = XposedHelpers.findClass(outerName + suffix, cl);
                    if (!classes.contains(c)) {
                        classes.add(c);
                    }
                } catch (Throwable ignored) {
                    // Not every QQ version has every inner class.
                }
            }
            int count = 0;
            for (Class<?> c : classes) {
                Method[] methods;
                try {
                    methods = c.getDeclaredMethods();
                } catch (Throwable t) {
                    continue;
                }
                for (Method method : methods) {
                    if (!Drawable.class.isAssignableFrom(method.getReturnType())) {
                        continue;
                    }
                    try {
                        XposedBridge.hookMethod(method, new XC_MethodHook() {
                            @Override
                            protected void afterHookedMethod(MethodHookParam param) {
                                Object result = param.getResult();
                                if (result instanceof Drawable) {
                                    BubbleDrawableRegistry.mark((Drawable) result);
                                }
                            }
                        });
                        count++;
                    } catch (Throwable ignored) {
                        // Already hooked or unavailable.
                    }
                }
            }
            XposedBridge.log(TAG + "bubble skin getter hooks: " + count);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "skip bubble skin getters: " + t);
        }
    }

    private static void hookBubbleContext(ClassLoader cl) {
        final XC_MethodHook bubbleHook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                enterBubble();
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                exitBubble();
            }
        };
        boolean any = false;
        try {
            Class<?> base = XposedHelpers.findClass(
                    "com.tencent.mobileqq.aio.msglist.holder.base.BaseMixContentComponent", cl);
            Class<?> skin = XposedHelpers.findClass(
                    "com.tencent.mobileqq.aio.msglist.holder.skin.AIOBubbleSkinInfo", cl);
            XposedHelpers.findAndHookMethod(base, "L2", skin, bubbleHook);
            any = true;
            XposedBridge.log(TAG + "bubble context hook: BaseMixContentComponent.L2");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "skip BaseMixContentComponent.L2: " + t);
        }
        try {
            Class<?> textContent = XposedHelpers.findClass(
                    "com.tencent.mobileqq.aio.msg.TextMsgContent", cl);
            Class<?> msgAp = XposedHelpers.findClass(
                    "com.tencent.mobileqq.aio.msg.ap", cl);
            Class<?> skin = XposedHelpers.findClass(
                    "com.tencent.mobileqq.aio.msglist.holder.skin.AIOBubbleSkinInfo", cl);
            XposedHelpers.findAndHookMethod(textContent, "o",
                    msgAp, Drawable.class, int.class, int.class, skin, bubbleHook);
            any = true;
            XposedBridge.log(TAG + "bubble context hook: TextMsgContent.o");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "skip TextMsgContent.o: " + t);
        }
        if (!any) {
            XposedBridge.log(TAG + "no QQ NT bubble hooks matched; using fallback heuristics");
        }
    }

    private static void enterBubble() {
        Integer depth = BUBBLE_DEPTH.get();
        BUBBLE_DEPTH.set(depth == null ? 1 : depth + 1);
    }

    private static void exitBubble() {
        Integer depth = BUBBLE_DEPTH.get();
        if (depth == null || depth <= 1) {
            BUBBLE_DEPTH.remove();
        } else {
            BUBBLE_DEPTH.set(depth - 1);
        }
    }

    static boolean inBubbleContext() {
        Integer depth = BUBBLE_DEPTH.get();
        return depth != null && depth > 0;
    }

    private static final ThreadLocal<ArrayList<int[]>> SHAPE_STACK = new ThreadLocal<>();

    /**
     * Light neutral fills drawn as big rectangles/rounded rectangles (QQ's
     * Compose/Canvas-drawn title bars and panels) are backgrounds too. Temporarily
     * swap their paint colour to the background palette while keeping text,
     * strokes, icons and bitmaps untouched.
     */
    private static void swapShapeBackground(
            XC_MethodHook.MethodHookParam param, boolean requireLarge) {
        Paint paint = findPaint(param.args);
        int[] changed = null;
        if (paint != null && paint.getStyle() == Paint.Style.FILL
                && (!requireLarge || isLargeShape(param.args))) {
            final int original = paint.getColor();
            if (isLightNeutralSurface(original)) {
                final int mapped = mapBackgroundColor(original);
                if (mapped != original) {
                    withoutMapping(() -> paint.setColor(mapped));
                    changed = new int[]{original};
                }
            }
        }
        ArrayList<int[]> stack = SHAPE_STACK.get();
        if (stack == null) {
            stack = new ArrayList<>();
            SHAPE_STACK.set(stack);
        }
        stack.add(changed);
    }

    private static void restoreShapeBackground(XC_MethodHook.MethodHookParam param) {
        ArrayList<int[]> stack = SHAPE_STACK.get();
        if (stack == null || stack.isEmpty()) {
            return;
        }
        int[] changed = stack.remove(stack.size() - 1);
        if (stack.isEmpty()) {
            SHAPE_STACK.remove();
        }
        if (changed != null) {
            final Paint paint = findPaint(param.args);
            if (paint != null) {
                final int original = changed[0];
                withoutMapping(() -> paint.setColor(original));
            }
        }
    }

    private static final XC_MethodHook SHAPE_BACKGROUND_HOOK = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            swapShapeBackground(param, true);
        }

        @Override
        protected void afterHookedMethod(MethodHookParam param) {
            restoreShapeBackground(param);
        }
    };

    /** drawPaint() fills the whole current clip, so its fill is a background too. */
    private static final XC_MethodHook FILL_BACKGROUND_HOOK = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            swapShapeBackground(param, false);
        }

        @Override
        protected void afterHookedMethod(MethodHookParam param) {
            restoreShapeBackground(param);
        }
    };

    private static final ThreadLocal<ArrayList<RadiusState>> GRADIENT_STACK = new ThreadLocal<>();

    private static final class RadiusState {
        final GradientDrawable gradient;
        final float radius;
        final float[] radii;

        RadiusState(GradientDrawable gradient, float radius, float[] radii) {
            this.gradient = gradient;
            this.radius = radius;
            this.radii = radii;
        }
    }

    /**
     * Marks the real QQ bubble shape (GradientDrawable inside a bubble skin
     * drawable) and draws it with the maximum corner radius, then restores it.
     * This avoids clipping a whole multi-layer reply bubble at the View bounds.
     */
    private static final XC_MethodHook GRADIENT_RADIUS_HOOK = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            RadiusState state = null;
            if (param.thisObject instanceof GradientDrawable) {
                GradientDrawable gradient = (GradientDrawable) param.thisObject;
                if (BubbleDrawableRegistry.isBubbleGradient(gradient)
                        && gradient.getShape() == GradientDrawable.RECTANGLE) {
                    Rect bounds = gradient.getBounds();
                    int width = bounds.width();
                    int height = bounds.height();
                    if (width > 0 && height > 0) {
                        float target = Math.min(width, height) * 0.5f;
                        float radius = gradient.getCornerRadius();
                        float[] radii = gradient.getCornerRadii();
                        boolean needs = radius < target - 0.5f;
                        if (!needs && radii != null) {
                            for (float r : radii) {
                                if (r < target - 0.5f) {
                                    needs = true;
                                    break;
                                }
                            }
                        }
                        if (needs) {
                            state = new RadiusState(gradient, radius,
                                    radii == null ? null : radii.clone());
                            gradient.mutate();
                            gradient.setCornerRadius(target);
                        }
                    }
                }
            }
            ArrayList<RadiusState> stack = GRADIENT_STACK.get();
            if (stack == null) {
                stack = new ArrayList<>();
                GRADIENT_STACK.set(stack);
            }
            stack.add(state);
        }

        @Override
        protected void afterHookedMethod(MethodHookParam param) {
            ArrayList<RadiusState> stack = GRADIENT_STACK.get();
            if (stack == null || stack.isEmpty()) {
                return;
            }
            RadiusState state = stack.remove(stack.size() - 1);
            if (stack.isEmpty()) {
                GRADIENT_STACK.remove();
            }
            if (state != null) {
                if (state.radii != null) {
                    state.gradient.setCornerRadii(state.radii);
                } else {
                    state.gradient.setCornerRadius(state.radius);
                }
            }
        }
    };

    private static Paint findPaint(Object[] args) {
        for (Object arg : args) {
            if (arg instanceof Paint) {
                return (Paint) arg;
            }
        }
        return null;
    }

    private static boolean isLargeShape(Object[] args) {
        float width = 0f;
        float height = 0f;
        if (args.length > 0 && args[0] instanceof RectF) {
            RectF r = (RectF) args[0];
            width = r.width();
            height = r.height();
        } else if (args.length > 0 && args[0] instanceof Rect) {
            Rect r = (Rect) args[0];
            width = r.width();
            height = r.height();
        } else if (args.length >= 4 && args[0] instanceof Float && args[1] instanceof Float
                && args[2] instanceof Float && args[3] instanceof Float) {
            width = Math.abs((Float) args[2] - (Float) args[0]);
            height = Math.abs((Float) args[3] - (Float) args[1]);
        }
        if (width <= 0f || height <= 0f) {
            return false;
        }
        float density = Resources.getSystem().getDisplayMetrics().density;
        return width >= 64f * density && height >= 16f * density;
    }

    private static boolean isLightNeutralSurface(int color) {
        int alpha = color >>> 24;
        if (alpha < 16) {
            return false;
        }
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        return min >= 195 && max - min <= 30;
    }

    private static final XC_MethodHook BACKGROUND_HOOK = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            if (!(param.thisObject instanceof View) || param.args.length < 1) {
                return;
            }
            View view = (View) param.thisObject;
            Object arg = param.args[0];
            if (!(arg instanceof Drawable)) {
                return;
            }
            Drawable drawable = (Drawable) arg;
            Drawable forced = BottomBarStyler.backgroundFor(view);
            if (forced != null) {
                // QQ keeps resetting its native full-width background; never let it back.
                param.args[0] = forced;
                return;
            }
            if (drawable instanceof CapsuleDrawable || drawable instanceof TintMaskDrawable) {
                param.args[0] = DialogStyler.squareIncoming(view, drawable);
                return;
            }
            boolean bubble = BackgroundTinter.isBubbleLike(drawable);
            BackgroundTinter.tintBackground(drawable);
            if (!bubble && BackgroundTinter.needsMaskTint(drawable)) {
                param.args[0] = new TintMaskDrawable(drawable,
                        BackgroundTinter.backgroundTintColor());
            }
            param.args[0] = DialogStyler.squareIncoming(view, (Drawable) param.args[0]);
        }
    };

    private static boolean isBubbleBackground(View view, Drawable drawable) {
        if (drawable == null || drawable instanceof CapsuleDrawable) {
            return false;
        }
        if (inBubbleContext() || BubbleDrawableRegistry.isBubble(drawable)) {
            return true;
        }
        if (classChainContains(drawable, "bubble") || classChainContains(view, "bubble")) {
            return true;
        }
        int id = view.getId();
        if (id != View.NO_ID) {
            try {
                String entry = view.getResources().getResourceEntryName(id);
                if (entry != null && entry.toLowerCase(Locale.ROOT).contains("bubble")) {
                    return true;
                }
            } catch (Throwable ignored) {
                // Id is not backed by a resource entry.
            }
        }
        return false;
    }

    private static boolean classChainContains(Object object, String needle) {
        for (Class<?> c = object.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            if (c.getName().toLowerCase(Locale.ROOT).contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static int mapColor(int color) {
        if (Boolean.TRUE.equals(SUSPEND_MAPPING.get()) || !ModulePrefs.monet()) {
            return color;
        }
        return Material3Palette.get().map(color);
    }

    static int mapBackgroundColor(int color) {
        if (Boolean.TRUE.equals(SUSPEND_MAPPING.get()) || !ModulePrefs.monet()) {
            return color;
        }
        return Material3Palette.get().mapBackground(color);
    }

    static int mapBubbleBackgroundColor(int color) {
        if (Boolean.TRUE.equals(SUSPEND_MAPPING.get()) || !ModulePrefs.monet()) {
            return color;
        }
        return Material3Palette.get().mapBubbleBackground(color);
    }

    /** Runs palette setup while hooks stay installed but must not transform colours. */
    static void withoutMapping(Runnable action) {
        Boolean previous = SUSPEND_MAPPING.get();
        SUSPEND_MAPPING.set(Boolean.TRUE);
        try {
            action.run();
        } finally {
            if (previous == null) {
                SUSPEND_MAPPING.remove();
            } else {
                SUSPEND_MAPPING.set(previous);
            }
        }
    }

    private static final XC_MethodHook MAP_INT_ARG = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            if (param.args.length > 0 && param.args[0] instanceof Integer) {
                param.args[0] = mapColor((Integer) param.args[0]);
            }
        }
    };

    private static final XC_MethodHook MAP_BG_INT_ARG = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            if (param.args.length > 0 && param.args[0] instanceof Integer) {
                param.args[0] = mapBackgroundColor((Integer) param.args[0]);
            }
        }
    };

    private static final XC_MethodHook MAP_FIRST_INT_ARG = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            if (param.args.length > 0 && param.args[0] instanceof Integer) {
                param.args[0] = mapColor((Integer) param.args[0]);
            }
        }
    };

    private static final XC_MethodHook MAP_BG_FIRST_INT_ARG = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            if (param.args.length > 0 && param.args[0] instanceof Integer) {
                param.args[0] = mapBackgroundColor((Integer) param.args[0]);
            }
        }
    };

    private static final XC_MethodHook MAP_FIRST_INT_ARRAY_ARG = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            if (param.args.length > 0 && param.args[0] instanceof int[]) {
                int[] colors = (int[]) param.args[0];
                for (int i = 0; i < colors.length; i++) {
                    colors[i] = mapColor(colors[i]);
                }
            }
        }
    };

    private static final XC_MethodHook MAP_BG_FIRST_INT_ARRAY_ARG = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            if (param.args.length > 0 && param.args[0] instanceof int[]) {
                int[] colors = (int[]) param.args[0];
                for (int i = 0; i < colors.length; i++) {
                    colors[i] = mapBackgroundColor(colors[i]);
                }
            }
        }
    };

    private static final XC_MethodHook MAP_RETURN = new XC_MethodHook() {
        @Override
        protected void afterHookedMethod(MethodHookParam param) {
            Object result = param.getResult();
            if (result instanceof Integer) {
                param.setResult(mapColor((Integer) result));
            }
        }
    };

    private static final XC_MethodHook MAP_LONG_ARG = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            if (param.args.length > 0 && param.args[0] instanceof Long) {
                try {
                    long colorLong = (Long) param.args[0];
                    int argb = Color.toArgb(colorLong);
                    param.args[0] = Color.pack(mapColor(argb));
                } catch (Throwable ignored) {
                    // Unknown colour space: leave untouched.
                }
            }
        }
    };

    private static final XC_MethodHook MAP_BG_LONG_ARG = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            if (param.args.length > 0 && param.args[0] instanceof Long) {
                try {
                    long colorLong = (Long) param.args[0];
                    int argb = Color.toArgb(colorLong);
                    param.args[0] = Color.pack(mapBackgroundColor(argb));
                } catch (Throwable ignored) {
                    // Unknown colour space: leave untouched.
                }
            }
        }
    };

    private static final XC_MethodHook BG_COLOR_OVERLOAD_HOOK = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            if (param.args.length < 1) {
                return;
            }
            Object arg = param.args[0];
            if (arg instanceof Integer) {
                param.args[0] = mapBackgroundColor((Integer) arg);
            } else if (arg instanceof Long) {
                try {
                    int argb = Color.toArgb((Long) arg);
                    param.args[0] = Color.pack(mapBackgroundColor(argb));
                } catch (Throwable ignored) {
                    // Unknown colour space: leave untouched.
                }
            }
        }
    };

    private static final XC_MethodHook MAP_ARGB_CHANNELS = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            if (param.args.length < 4) {
                return;
            }
            int a = (Integer) param.args[0];
            int r = (Integer) param.args[1];
            int g = (Integer) param.args[2];
            int b = (Integer) param.args[3];
            int mapped = mapColor((a << 24) | (r << 16) | (g << 8) | b);
            param.args[0] = mapped >>> 24;
            param.args[1] = (mapped >> 16) & 0xFF;
            param.args[2] = (mapped >> 8) & 0xFF;
            param.args[3] = mapped & 0xFF;
        }
    };

    private static final XC_MethodHook MAP_RGB_CHANNELS = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            if (param.args.length < 3) {
                return;
            }
            int r = (Integer) param.args[0];
            int g = (Integer) param.args[1];
            int b = (Integer) param.args[2];
            int mapped = mapColor(0xFF000000 | (r << 16) | (g << 8) | b);
            param.args[0] = (mapped >> 16) & 0xFF;
            param.args[1] = (mapped >> 8) & 0xFF;
            param.args[2] = mapped & 0xFF;
        }
    };

    private static void hookMethod(ClassLoader cl, String className, String method,
                                   Object... paramTypesAndCallback) {
        try {
            XposedHelpers.findAndHookMethod(className, cl, method, paramTypesAndCallback);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "skip " + className + "#" + method + ": " + t);
        }
    }

    private static void hookAll(ClassLoader cl, String className, String method,
                                XC_MethodHook callback) {
        try {
            Class<?> clazz = XposedHelpers.findClass(className, cl);
            XposedBridge.hookAllMethods(clazz, method, callback);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "skip " + className + "#" + method + ": " + t);
        }
    }

    private static void hookAllConstructors(ClassLoader cl, String className,
                                            XC_MethodHook callback) {
        try {
            Class<?> clazz = XposedHelpers.findClass(className, cl);
            XposedBridge.hookAllConstructors(clazz, callback);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "skip " + className + " constructors: " + t);
        }
    }
}
