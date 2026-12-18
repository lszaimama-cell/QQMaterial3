package io.github.qqmaterial3;

import android.view.View;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Fades the page container out briefly before switching ViewPager2 pages, then
 * fades the new page in. QQ's main tab pages live in a ViewPager2 (new tab
 * frame layout), so this follows the same fade language as the bottom bar.
 */
final class PageFadeStyler {
    private static final String TAG = "[QQ-M3] ";
    private static final ThreadLocal<Boolean> ALLOW = ThreadLocal.withInitial(() -> false);

    private PageFadeStyler() {
    }

    static void install(ClassLoader cl) {
        try {
            Class<?> viewPager2 = XposedHelpers.findClass(
                    "androidx.viewpager2.widget.ViewPager2", cl);
            XposedBridge.hookAllMethods(viewPager2, "setCurrentItem", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(ALLOW.get()) || !ModulePrefs.pageFade()) {
                        return;
                    }
                    if (!(param.thisObject instanceof View) || param.args.length < 1
                            || !(param.args[0] instanceof Integer)) {
                        return;
                    }
                    final View pager = (View) param.thisObject;
                    final int target = (Integer) param.args[0];
                    int current;
                    try {
                        current = (Integer) XposedHelpers.callMethod(pager, "getCurrentItem");
                    } catch (Throwable t) {
                        return;
                    }
                    if (target == current || !pager.isAttachedToWindow()) {
                        return;
                    }
                    // Swallow the original call and do it after the fade-out.
                    param.setResult(null);
                    pager.animate().cancel();
                    pager.animate().alpha(0f).setDuration(110).withEndAction(() -> {
                        pager.setAlpha(0f);
                        try {
                            ALLOW.set(Boolean.TRUE);
                            try {
                                XposedHelpers.callMethod(pager, "setCurrentItem", target, false);
                            } catch (Throwable noTwoArg) {
                                XposedHelpers.callMethod(pager, "setCurrentItem", target);
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            ALLOW.set(Boolean.FALSE);
                        }
                        pager.animate().alpha(1f).setDuration(200)
                                .withEndAction(() -> pager.setAlpha(1f)).start();
                    }).start();
                }
            });
            XposedBridge.log(TAG + "page fade hook installed");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "skip page fade hook: " + t);
        }
    }
}
