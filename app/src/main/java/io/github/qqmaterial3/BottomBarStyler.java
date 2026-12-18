package io.github.qqmaterial3;

import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Decoration for QQ's main bottom tab bar, inspired by the KernelSU manager
 * style: a compact floating white capsule with a tinted inner track and a
 * filled primary capsule for the selected tab.
 */
final class BottomBarStyler {
    private static final String TAB_LAYOUT = "com.tencent.mobileqq.widget.QQTabLayout";
    private static final String TAB_WIDGET = "com.tencent.mobileqq.widget.QQTabWidget";
    private static final Map<View, Boolean> STYLED =
            Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final Map<View, Boolean> TAB_LAYOUTS =
            Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final Map<View, Drawable> OWN_BACKGROUNDS =
            Collections.synchronizedMap(new WeakHashMap<View, Drawable>());
    private static final Map<View, Boolean> LISTENER_ADDED =
            Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final Map<View, Boolean> TAB_STATE =
            Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final Map<View, Drawable> TAB_BG =
            Collections.synchronizedMap(new WeakHashMap<View, Drawable>());
    private static final Map<View, ValueAnimator> TAB_ANIM =
            Collections.synchronizedMap(new WeakHashMap<View, ValueAnimator>());
    private static final Map<TextView, Integer> ORIGINAL_TEXT_COLORS =
            Collections.synchronizedMap(new WeakHashMap<TextView, Integer>());
    private static final Map<View, Float> SHIFTED =
            Collections.synchronizedMap(new WeakHashMap<View, Float>());
    private static volatile long LAST_ANIM_UNTIL = 0L;

    private BottomBarStyler() {
    }

    static void styleIfNeeded(View view) {
        String name = view.getClass().getName();
        if (!TAB_LAYOUT.equals(name) && !TAB_WIDGET.equals(name)) {
            return;
        }
        if (STYLED.containsKey(view)) {
            return;
        }
        STYLED.put(view, Boolean.TRUE);
        if (TAB_LAYOUT.equals(name)) {
            TAB_LAYOUTS.put(view, Boolean.TRUE);
        }
        try {
            // Apply the container immediately so the native full-width bar is
            // never shown during startup; refine after layout/insets arrive.
            apply(view);
            view.post(() -> apply(view));
        } catch (Throwable ignored) {
        }
    }

    static boolean isTabBar(View view) {
        if (view == null) {
            return false;
        }
        String name = view.getClass().getName();
        return TAB_LAYOUT.equals(name) || TAB_WIDGET.equals(name);
    }

    /** Persistent background used as the only background a tab bar may keep. */
    static Drawable backgroundFor(View view) {
        if (!isTabBar(view)) {
            return null;
        }
        Drawable cached = OWN_BACKGROUNDS.get(view);
        if (cached != null) {
            return cached;
        }
        try {
            Context context = view.getContext();
            float density = context.getResources().getDisplayMetrics().density;
            Material3Palette palette = Material3Palette.get();
            GradientDrawable outer = pill(palette.bottomOuterColor());
            GradientDrawable track = pill(palette.bottomTrackColor());
            LayerDrawable layered = new LayerDrawable(new Drawable[]{outer, track});
            int inset = Math.round(5f * density);
            layered.setLayerInset(1, inset, inset, inset, inset);
            OWN_BACKGROUNDS.put(view, layered);
            return layered;
        } catch (Throwable t) {
            return null;
        }
    }

    static void onVisibilityMaybe(View view) {
        if (view == null) {
            return;
        }
        if (view.getClass().getName().contains("QQBlurViewWrapper")) {
            if (view.getVisibility() != View.GONE) {
                ViewParent parent = view.getParent();
                if (parent instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) parent;
                    for (int i = 0; i < group.getChildCount(); i++) {
                        if (isTabBar(group.getChildAt(i))) {
                            view.setVisibility(View.GONE);
                            return;
                        }
                    }
                }
            }
            return;
        }
        if (view instanceof TextView) {
            enforceTabLabelVisibility((TextView) view);
        }
    }

    private static void enforceTabLabelVisibility(TextView textView) {
        CharSequence text = textView.getText();
        String value = text == null ? "" : text.toString();
        if (value.isEmpty() || value.matches("[0-9+]+") || value.length() < 2) {
            return;
        }
        View tab = findAncestorTab(textView);
        if (tab == null) {
            return;
        }
        Boolean selected = TAB_STATE.get(tab);
        if (selected == null) {
            return;
        }
        // Text is always visible in the 1.21+ layout; never let QQ or
        // another hook hide the unselected labels again.
        if (textView.getVisibility() != View.VISIBLE) {
            textView.setVisibility(View.VISIBLE);
        }
        scheduleRecenter(tab);
    }

    private static View findAncestorTab(View view) {
        View current = view;
        for (int depth = 0; current != null && depth < 8; depth++) {
            if (current.getClass().getName().endsWith("$TabView")) {
                return current;
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    private static void scheduleRecenter(final View tab) {
        try {
            tab.post(() -> recenterUnselected(tab));
        } catch (Throwable ignored) {
        }
    }

    private static float density(View v) {
        return v.getResources().getDisplayMetrics().density;
    }

    private static void shiftView(View target, float delta) {
        if (target == null || Math.abs(delta) <= 1f) {
            return;
        }
        float shift = target.getTranslationY() + delta;
        target.setTranslationY(shift);
        SHIFTED.put(target, shift);
    }

    private static void recenterUnselected(final View tab) {
        try {
            if (tab.getHeight() <= 0 || !(tab instanceof ViewGroup)) {
                return;
            }
            resetShiftsIn(tab);
            int[] tabLoc = new int[2];
            tab.getLocationInWindow(tabLoc);
            float tabCenter = tabLoc[1] + tab.getHeight() / 2f;
            boolean selected = Boolean.TRUE.equals(TAB_STATE.get(tab));
            View icon = findIconView(tab);
            if (icon == null || icon.getHeight() <= 0) {
                centerContentBounds(tab, tabCenter);
                return;
            }
            int[] iconLoc = new int[2];
            icon.getLocationInWindow(iconLoc);
            float iconCenter = iconLoc[1] + icon.getHeight() / 2f;
            View label = selected ? findVisibleLabel(tab) : null;
            boolean labelBeside = false;
            int[] labelLoc = new int[2];
            if (label != null && label.getHeight() > 0) {
                label.getLocationInWindow(labelLoc);
                float labelCenterX = labelLoc[0] + label.getWidth() / 2f;
                float iconCenterX = iconLoc[0] + icon.getWidth() / 2f;
                labelBeside = labelCenterX > iconCenterX + icon.getWidth() * 0.25f;
            }
            // Align the whole icon + label group to the vertical centre. For a
            // vertical OEM layout, first pull the label up close to the icon.
            if (!labelBeside && label != null && label.getHeight() > 0) {
                int iconTop = iconLoc[1];
                int iconBottom = iconLoc[1] + icon.getHeight();
                if (labelLoc[1] >= iconTop && labelLoc[1] >= iconBottom - 2) {
                    float currentGap = labelLoc[1] - iconBottom;
                    float desiredGap = Math.round(2f * density(tab));
                    shiftView(label, desiredGap - currentGap);
                }
            }
            centerContentBounds(tab, tabCenter);
        } catch (Throwable ignored) {
        }
    }

    private static void applyContentOrientation(View tab, boolean selected) {
        try {
            View icon = findIconView(tab);
            View label = findVisibleLabel(tab);
            if (icon == null || label == null) {
                return;
            }
            ViewGroup container = lowestCommonAncestor(icon, label, tab);
            if (container instanceof LinearLayout) {
                LinearLayout linear = (LinearLayout) container;
                linear.setGravity(Gravity.CENTER);
                linear.setBaselineAligned(false);
                if (linear.getOrientation() != LinearLayout.HORIZONTAL) {
                    linear.setOrientation(LinearLayout.HORIZONTAL);
                    linear.requestLayout();
                    tab.postDelayed(() -> recenterUnselected(tab), 60L);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static ViewGroup lowestCommonAncestor(View first, View second, View stopAt) {
        View current = first;
        for (int depth = 0; current != null && depth < 10; depth++) {
            if (isDescendantOf(second, current)) {
                if (current instanceof ViewGroup) {
                    return (ViewGroup) current;
                }
                return null;
            }
            if (current == stopAt) {
                break;
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    private static void centerContentBounds(View tab, float tabCenter) {
        int[] bounds = new int[2];
        if (!contentBounds(tab, bounds) || !(tab instanceof ViewGroup)) {
            return;
        }
        float contentCenter = (bounds[0] + bounds[1]) / 2f;
        float delta = tabCenter - contentCenter;
        if (Math.abs(delta) <= 1f) {
            return;
        }
        ViewGroup group = (ViewGroup) tab;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() == View.VISIBLE) {
                shiftView(child, delta);
            }
        }
    }

    private static boolean containsVisibleLabel(View view) {
        if (view.getVisibility() != View.VISIBLE) {
            return false;
        }
        if (isLabelLike(view)) {
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsVisibleLabel(group.getChildAt(i))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static View findVisibleLabel(View view) {
        if (view.getVisibility() != View.VISIBLE) {
            return null;
        }
        if (isLabelLike(view)) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findVisibleLabel(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static boolean contentBounds(View view, int[] bounds) {
        if (view == null || view.getVisibility() != View.VISIBLE) {
            return false;
        }
        boolean isLeaf = !(view instanceof ViewGroup) || ((ViewGroup) view).getChildCount() == 0;
        if (isLeaf) {
            if (view.getHeight() <= 0) {
                return false;
            }
            int[] loc = new int[2];
            view.getLocationInWindow(loc);
            int top = loc[1];
            int bottom = loc[1] + view.getHeight();
            if (bounds[1] == 0 || top < bounds[0]) {
                bounds[0] = top;
            }
            if (bottom > bounds[1]) {
                bounds[1] = bottom;
            }
            return true;
        }
        boolean found = false;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                found |= contentBounds(group.getChildAt(i), bounds);
            }
        }
        if (!found && view.getHeight() > 0) {
            int[] loc = new int[2];
            view.getLocationInWindow(loc);
            bounds[0] = loc[1];
            bounds[1] = loc[1] + view.getHeight();
            return true;
        }
        return found;
    }

    private static boolean isLabelLike(View view) {
        if (!(view instanceof TextView)) {
            return false;
        }
        CharSequence text = ((TextView) view).getText();
        String value = text == null ? "" : text.toString();
        return value.length() >= 2 && !value.matches("[0-9+]+");
    }

    private static boolean containsLabelLike(View view) {
        if (view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            String value = text == null ? "" : text.toString();
            if (value.length() >= 2 && !value.matches("[0-9+]+")) {
                return true;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsLabelLike(group.getChildAt(i))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static View findIconView(View tab) {
        List<View> images = new ArrayList<>();
        List<View> texts = new ArrayList<>();
        collectIconCandidates(tab, images, texts);
        View best = null;
        int bestArea = 0;
        for (View candidate : images) {
            String name = candidate.getClass().getName().toLowerCase(Locale.ROOT);
            if (name.contains("badge") || name.contains("reddot") || name.contains("redtouch")) {
                continue;
            }
            int area = candidate.getWidth() * candidate.getHeight();
            if (area > bestArea) {
                bestArea = area;
                best = candidate;
            }
        }
        if (best != null) {
            return best;
        }
        for (View candidate : texts) {
            int area = candidate.getWidth() * candidate.getHeight();
            if (area > bestArea) {
                bestArea = area;
                best = candidate;
            }
        }
        if (best == null && tab instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) tab;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child.getVisibility() != View.VISIBLE
                        || child instanceof TextView) {
                    continue;
                }
                int area = child.getWidth() * child.getHeight();
                if (area > bestArea) {
                    bestArea = area;
                    best = child;
                }
            }
        }
        return best;
    }

    private static void collectIconCandidates(View view, List<View> images,
                                              List<View> texts) {
        if (view.getVisibility() != View.VISIBLE) {
            return;
        }
        if (view.getClass().getName().endsWith("$TabView")) {
            // Start below the tab itself.
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    collectIconCandidates(group.getChildAt(i), images, texts);
                }
            }
            return;
        }
        if (view instanceof ImageView) {
            images.add(view);
        } else if (view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            String value = text == null ? "" : text.toString();
            if (value.length() <= 1 && !value.matches("[0-9+]+")) {
                texts.add(view);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collectIconCandidates(group.getChildAt(i), images, texts);
            }
        }
    }

    private static void resetShiftsIn(View tab) {
        List<View> keys;
        synchronized (SHIFTED) {
            keys = new ArrayList<>(SHIFTED.keySet());
        }
        for (View view : keys) {
            if (view != null && isDescendantOf(view, tab)) {
                view.setTranslationY(0f);
                SHIFTED.remove(view);
            }
        }
    }

    private static boolean isDescendantOf(View view, View ancestor) {
        View current = view;
        for (int depth = 0; current != null && depth < 10; depth++) {
            if (current == ancestor) {
                return true;
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    static void onSelectionMaybe(View selectedView) {
        if (TAB_LAYOUTS.isEmpty() || selectedView == null) {
            return;
        }
        ViewParent parent = selectedView.getParent();
        for (int depth = 0; parent != null && depth < 8; depth++) {
            if (parent instanceof View && TAB_LAYOUTS.containsKey(parent)) {
                final View bar = (View) parent;
                bar.post(() -> restyleTabs(bar));
                return;
            }
            parent = parent.getParent();
        }
    }

    private static void apply(final View view) {
        try {
            Context context = view.getContext();
            float density = context.getResources().getDisplayMetrics().density;
            ViewParent parent = view.getParent();
            if (parent instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) parent;
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    if (child != view
                            && child.getClass().getName().contains("QQBlurViewWrapper")) {
                        child.setVisibility(View.GONE);
                    }
                }
            }
            int insetBottom = 0;
            try {
                WindowInsets insets = view.getRootWindowInsets();
                if (insets != null) {
                    insetBottom = insets.getSystemWindowInsetBottom();
                }
            } catch (Throwable ignored) {
            }
            if (insetBottom == 0) {
                try {
                    int id = context.getResources().getIdentifier(
                            "navigation_bar_height", "dimen", "android");
                    if (id != 0) {
                        insetBottom = context.getResources().getDimensionPixelSize(id);
                    }
                } catch (Throwable ignored) {
                }
            }
            ViewGroup.LayoutParams lp = view.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) lp;
                int side = Math.round(14f * density);
                margins.leftMargin = side;
                margins.rightMargin = side;
                margins.bottomMargin = insetBottom + Math.round(24f * density);
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                if (TAB_LAYOUT.equals(view.getClass().getName())) {
                    lp.height = Math.round(54f * density);
                }
                if (lp instanceof FrameLayout.LayoutParams) {
                    ((FrameLayout.LayoutParams) lp).gravity =
                            Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                }
                view.setPadding(view.getPaddingLeft(), 0, view.getPaddingRight(), 0);
                view.setLayoutParams(lp);
            }

            final Drawable layered = backgroundFor(view);
            if (layered != null) {
                ColorHooks.withoutMapping(() -> view.setBackground(layered));
            }
            view.setElevation(7f * density);

            if (TAB_LAYOUT.equals(view.getClass().getName())) {
                restyleTabs(view);
            }
            if (!LISTENER_ADDED.containsKey(view)) {
                LISTENER_ADDED.put(view, Boolean.TRUE);
                view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                    hideBackdrop(v);
                    if (TAB_LAYOUT.equals(v.getClass().getName())) {
                        restyleTabs(v);
                    }
                });
                // QQ builds tab contents a little after attach; keep enforcing
                // the unselected icon-only layout until those views exist.
                for (long delay : new long[]{120L, 320L, 800L, 1500L, 2500L}) {
                    view.postDelayed(() -> restyleTabs(view), delay);
                }
            }
        } catch (Throwable ignored) {
            // Fall back to QQ's original bar if the hierarchy differs.
        }
    }

    private static void hideBackdrop(View view) {
        ViewParent parent = view.getParent();
        if (parent instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) parent;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child != view
                        && child.getClass().getName().contains("QQBlurViewWrapper")
                        && child.getVisibility() != View.GONE) {
                    child.setVisibility(View.GONE);
                }
            }
        }
    }

    private static GradientDrawable pill(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(10000f);
        drawable.setColor(color);
        return drawable;
    }

    private static void restyleTabs(final View bar) {
        try {
            List<View> tabs = new ArrayList<>();
            collectTabViews(bar, tabs);
            if (tabs.isEmpty()) {
                return;
            }
            int selected = selectedIndex(bar);
            if (selected < 0 || selected >= tabs.size()) {
                selected = 0;
                for (int i = 0; i < tabs.size(); i++) {
                    if (tabs.get(i).isSelected()) {
                        selected = i;
                        break;
                    }
                }
            }
            Context context = bar.getContext();
            float density = context.getResources().getDisplayMetrics().density;
            Material3Palette palette = Material3Palette.get();
            int selectedColor = palette.bottomSelectedColor();
            int onSelected = palette.bottomOnSelectedColor();
            int inset = Math.round(5f * density);
            boolean anyChanged = false;
            for (int i = 0; i < tabs.size(); i++) {
                View tab = tabs.get(i);
                boolean isSelected = i == selected;
                Boolean previous = TAB_STATE.get(tab);
                if (previous == null || previous != isSelected) {
                    anyChanged = true;
                    break;
                }
            }
            if (anyChanged) {
                boolean hadState = false;
                for (View tab : tabs) {
                    if (TAB_STATE.containsKey(tab)) {
                        hadState = true;
                        break;
                    }
                }
                if (hadState) {
                    LAST_ANIM_UNTIL = SystemClock.uptimeMillis() + 420L;
                    bar.postDelayed(() -> restyleTabs(bar), 450L);
                }
            }
            for (int i = 0; i < tabs.size(); i++) {
                final View tab = tabs.get(i);
                final boolean isSelected = i == selected;
                normalizeTabLayout(tab, isSelected);
                Boolean previous = TAB_STATE.get(tab);
                boolean first = previous == null;
                boolean changed = first || previous != isSelected;
                if (!changed) {
                    if (SystemClock.uptimeMillis() < LAST_ANIM_UNTIL) {
                        continue;
                    }
                    // Enforce final layout after tabs/labels are created or
                    // layout changes, without replaying the selection animation.
                    if (isSelected && !TAB_BG.containsKey(tab)) {
                        GradientDrawable pill = pill(selectedColor);
                        final InsetDrawable bg = new InsetDrawable(pill, inset, inset, inset, inset);
                        TAB_BG.put(tab, bg);
                        ColorHooks.withoutMapping(() -> tab.setBackground(bg));
                    }
                    styleContent(tab, tab, isSelected, onSelected, true);
                    applyContentOrientation(tab, isSelected);
                    continue;
                }
                TAB_STATE.put(tab, isSelected);
                animateTabBackground(tab, isSelected, selectedColor, inset, first);
                styleContent(tab, tab, isSelected, onSelected, first);
                applyContentOrientation(tab, isSelected);
            }
            if (SystemClock.uptimeMillis() >= LAST_ANIM_UNTIL) {
                for (View tab : tabs) {
                    if (TAB_STATE.get(tab) != null) {
                        scheduleRecenter(tab);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void animateTabBackground(final View tab, boolean isSelected,
                                             int selectedColor, int inset, boolean instant) {
        ValueAnimator old = TAB_ANIM.remove(tab);
        if (old != null) {
            old.cancel();
        }
        final Drawable oldBg = tab.getBackground();
        if (isSelected) {
            final InsetDrawable bg = new InsetDrawable(
                    pill(selectedColor), inset, inset, inset, inset);
            TAB_BG.put(tab, bg);
            if (instant) {
                bg.setAlpha(255);
                ColorHooks.withoutMapping(() -> tab.setBackground(bg));
                return;
            }
            bg.setAlpha(0);
            ColorHooks.withoutMapping(() -> tab.setBackground(bg));
            ValueAnimator anim = ValueAnimator.ofInt(0, 255);
            anim.setDuration(190);
            anim.addUpdateListener(a -> bg.setAlpha((Integer) a.getAnimatedValue()));
            anim.start();
            TAB_ANIM.put(tab, anim);
        } else {
            final Drawable current = TAB_BG.remove(tab);
            final Drawable fade = current != null ? current : oldBg;
            if (fade == null) {
                return;
            }
            if (instant) {
                if (tab.getBackground() == fade) {
                    ColorHooks.withoutMapping(() -> tab.setBackground(null));
                }
                return;
            }
            ValueAnimator anim = ValueAnimator.ofInt(fade.getAlpha(), 0);
            anim.setDuration(150);
            anim.addUpdateListener(a -> fade.setAlpha((Integer) a.getAnimatedValue()));
            anim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    if (!Boolean.TRUE.equals(TAB_STATE.get(tab))
                            && tab.getBackground() == fade) {
                        ColorHooks.withoutMapping(() -> tab.setBackground(null));
                    }
                }
            });
            anim.start();
            TAB_ANIM.put(tab, anim);
        }
    }

    private static void normalizeTabLayout(View tab, boolean selected) {
        normalizeLinearGroup(tab, 0);
    }

    private static void normalizeLinearGroup(View view, int depth) {
        if (!(view instanceof ViewGroup) || depth > 2) {
            return;
        }
        if (view instanceof LinearLayout) {
            try {
                LinearLayout linear = (LinearLayout) view;
                linear.setGravity(Gravity.CENTER);
                linear.setBaselineAligned(false);
                int left = linear.getPaddingLeft();
                int right = linear.getPaddingRight();
                if (linear.getPaddingTop() != 0 || linear.getPaddingBottom() != 0) {
                    linear.setPadding(left, 0, right, 0);
                }
            } catch (Throwable ignored) {
            }
        }
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof ViewGroup) {
                normalizeLinearGroup(child, depth + 1);
            }
        }
    }

    private static void styleContent(View view, final View tab, final boolean selected,
                                     final int onSelected, final boolean instant) {
        float density = view.getResources().getDisplayMetrics().density;
        if (view instanceof TextView) {
            final TextView textView = (TextView) view;
            CharSequence text = textView.getText();
            String value = text == null ? "" : text.toString();
            boolean badge = !value.isEmpty() && value.matches("[0-9+]+");
            boolean labelLike = !badge && value.length() >= 2;
            if (!ORIGINAL_TEXT_COLORS.containsKey(textView)) {
                ORIGINAL_TEXT_COLORS.put(textView, textView.getCurrentTextColor());
            }
            if (badge) {
                textView.setVisibility(View.VISIBLE);
            } else if (labelLike) {
                textView.animate().cancel();
                textView.setVisibility(View.VISIBLE);
                textView.setAlpha(1f);
                if (selected) {
                    final int color = onSelected;
                    ColorHooks.withoutMapping(() -> textView.setTextColor(color));
                } else {
                    Integer original = ORIGINAL_TEXT_COLORS.get(textView);
                    if (original != null) {
                        ColorHooks.withoutMapping(() -> textView.setTextColor(original));
                    }
                }
            } else {
                textView.animate().cancel();
                textView.setVisibility(View.VISIBLE);
                textView.setAlpha(1f);
                if (selected) {
                    final int color = onSelected;
                    ColorHooks.withoutMapping(() -> textView.setTextColor(color));
                } else {
                    Integer original = ORIGINAL_TEXT_COLORS.get(textView);
                    if (original != null) {
                        ColorHooks.withoutMapping(() -> textView.setTextColor(original));
                    }
                }
            }
        } else if (view instanceof ImageView) {
            ImageView imageView = (ImageView) view;
            if (selected) {
                final int color = onSelected;
                ColorHooks.withoutMapping(() -> imageView.setColorFilter(color));
            } else {
                imageView.clearColorFilter();
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                styleContent(group.getChildAt(i), tab, selected, onSelected, instant);
            }
        }
    }

    private static boolean isLoginActionText(String value) {
        String t = value.trim();
        return t.contains("一键登录") || "登录".equals(t) || t.contains("立即登录")
                || t.contains("确认登录") || t.contains("同意并登录")
                || "账号登录".equals(t) || "下一步".equals(t) || "进入QQ".equals(t);
    }

    private static boolean isLoginOptionText(String value) {
        String t = value.trim();
        return "账密登录".equals(t) || "其他登录方式".equals(t) || "注册账号".equals(t);
    }

    /** Theme actionable buttons so white label text never disappears on a light background. */
    static void styleButtonIfNeeded(final View view) {
        if (!ModulePrefs.monet() || !(view instanceof TextView)) {
            return;
        }
        try {
            TextView textView = (TextView) view;
            CharSequence cs = textView.getText();
            String value = cs == null ? "" : cs.toString().trim();
            if (value.isEmpty()) {
                return;
            }
            boolean knownAction = isLoginActionText(value);
            boolean genericButton = view instanceof Button;
            boolean loginOption = isLoginOptionText(value);
            if (!knownAction && !genericButton && !loginOption) {
                return;
            }
            Material3Palette palette = Material3Palette.get();
            final int primary = palette.bottomSelectedColor();
            final int onPrimary = palette.bottomOnSelectedColor();
            if (loginOption && !genericButton) {
                ColorHooks.withoutMapping(() -> textView.setTextColor(primary));
                return;
            }
            // Keep the bottom-bar "发送" button styling consistent; styleButton
            // receives it too, so use the same primary pill + on-primary text.
            ColorHooks.withoutMapping(() -> {
                if (knownAction || genericButton) {
                    GradientDrawable pill = new GradientDrawable();
                    pill.setShape(GradientDrawable.RECTANGLE);
                    pill.setCornerRadius(10000f);
                    pill.setColor(primary);
                    textView.setBackground(pill);
                    textView.setTextColor(onPrimary);
                    textView.setGravity(Gravity.CENTER);
                    int density = Math.round(textView.getResources().getDisplayMetrics().density);
                    if (knownAction) {
                        textView.setMinWidth(Math.round(64f * density));
                        textView.setMinHeight(Math.round(40f * density));
                        textView.setPadding(Math.round(16f * density), Math.round(8f * density),
                                Math.round(16f * density), Math.round(8f * density));
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    static void styleSendIfNeeded(final View view) {
        if (!ModulePrefs.sendButton() || !(view instanceof TextView)) {
            return;
        }
        CharSequence text = ((TextView) view).getText();
        if (text == null || !"发送".equals(text.toString())) {
            return;
        }
        try {
            Context context = view.getContext();
            float density = context.getResources().getDisplayMetrics().density;
            Material3Palette palette = Material3Palette.get();
            final GradientDrawable pill = pill(palette.bottomSelectedColor());
            final int textColor = palette.bottomOnSelectedColor();
            final TextView send = (TextView) view;
            send.setGravity(Gravity.CENTER);
            send.setMinWidth(Math.round(64f * density));
            send.setMinHeight(Math.round(40f * density));
            send.setPadding(Math.round(16f * density), Math.round(8f * density),
                    Math.round(16f * density), Math.round(8f * density));
            ColorHooks.withoutMapping(() -> {
                send.setBackground(pill);
                send.setTextColor(textColor);
            });
        } catch (Throwable ignored) {
        }
    }

    private static void collectTabViews(View view, List<View> out) {
        if (view.getClass().getName().endsWith("$TabView")) {
            out.add(view);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collectTabViews(group.getChildAt(i), out);
            }
        }
    }

    private static int selectedIndex(View bar) {
        try {
            Method method = bar.getClass().getMethod("getSelectedTabPosition");
            Object value = method.invoke(bar);
            if (value instanceof Integer) {
                return (Integer) value;
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static void styleContent(View view, final boolean selected,
                                     final int onSelected, int unselectedIconColor) {
        if (view instanceof TextView) {
            TextView textView = (TextView) view;
            CharSequence text = textView.getText();
            String value = text == null ? "" : text.toString();
            boolean badge = !value.isEmpty() && value.matches("[0-9+]+");
            // Two-or-more character non-numeric text is the tab label; single
            // glyphs are left alone so icon fonts keep working.
            boolean labelLike = !badge && value.length() >= 2;
            if (badge) {
                textView.setVisibility(View.VISIBLE);
            } else if (selected) {
                textView.setVisibility(View.VISIBLE);
                final int color = onSelected;
                ColorHooks.withoutMapping(() -> textView.setTextColor(color));
            } else if (labelLike) {
                textView.setVisibility(View.GONE);
            } else {
                textView.setVisibility(View.VISIBLE);
            }
        } else if (view instanceof ImageView) {
            ImageView imageView = (ImageView) view;
            if (selected) {
                final int color = onSelected;
                ColorHooks.withoutMapping(() -> imageView.setColorFilter(color));
            } else {
                imageView.clearColorFilter();
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                styleContent(group.getChildAt(i), selected, onSelected, unselectedIconColor);
            }
        }
    }
}
