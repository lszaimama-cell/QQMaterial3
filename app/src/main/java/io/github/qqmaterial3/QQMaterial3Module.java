package io.github.qqmaterial3;

import android.app.Activity;
import android.app.Application;
import android.content.Context;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Entry point (assets/xposed_init) for the QQ Material 3 LSPosed module.
 */
public class QQMaterial3Module implements IXposedHookLoadPackage {
    private static final String TAG = "[QQ-M3] ";
    private static final String[] TARGET_PACKAGES = {
            "com.tencent.mobileqq", // QQ
            "com.tencent.tim",      // TIM (same code base)
            "com.tencent.qqlite"    // QQ Lite
    };

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!isTarget(lpparam.packageName)) {
            return;
        }
        try {
            ModulePrefs.reload();
            ColorHooks.install(lpparam.classLoader);
            // Resources.getSystem() may not include the per-app dynamic colour
            // overlay; rebuild once the real Application context is available.
            try {
                XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class,
                        new XC_MethodHook() {
                            @Override
                            protected void afterHookedMethod(MethodHookParam param) {
                                try {
                                    ModulePrefs.reload();
                                    Context context = (Context) param.args[0];
                                    ColorHooks.withoutMapping(() ->
                                            Material3Palette.refresh(context.getResources(), context));
                                } catch (Throwable t) {
                                    XposedBridge.log(TAG + "palette refresh failed: " + t);
                                }
                            }
                        });
            } catch (Throwable t) {
                XposedBridge.log(TAG + "skip Application#attach: " + t);
            }
            // Re-check the wallpaper palette whenever a QQ activity comes back
            // to the foreground so entering the app always picks up the current
            // wallpaper without manual custom-colour changes.
            try {
                XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            ModulePrefs.reload();
                            if (param.thisObject instanceof Context) {
                                Context context = (Context) param.thisObject;
                                final boolean[] changed = {false};
                                ColorHooks.withoutMapping(() -> changed[0] =
                                        Material3Palette.refresh(context.getResources(), context));
                                if (changed[0] && param.thisObject instanceof Activity) {
                                    // Rebuild the visible UI with the new palette so
                                    // page backgrounds and the floating bottom bar
                                    // pick up custom/wallpaper colour changes too.
                                    ((Activity) param.thisObject).recreate();
                                }
                            }
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + "resume palette refresh failed: " + t);
                        }
                    }
                });
            } catch (Throwable t) {
                XposedBridge.log(TAG + "skip Activity#onResume: " + t);
            }
            XposedBridge.log(TAG + "active in " + lpparam.packageName
                    + " (" + lpparam.processName + ")");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "init failed: " + t);
            XposedBridge.log(t);
        }
    }

    private static boolean isTarget(String packageName) {
        for (String pkg : TARGET_PACKAGES) {
            if (pkg.equals(packageName)) {
                return true;
            }
        }
        return false;
    }
}
