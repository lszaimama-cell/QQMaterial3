package io.github.qqmaterial3;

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
                                    if (!Material3Palette.get().isDynamic()) {
                                        Context context = (Context) param.args[0];
                                        ColorHooks.withoutMapping(() ->
                                                Material3Palette.refresh(context.getResources()));
                                    }
                                } catch (Throwable t) {
                                    XposedBridge.log(TAG + "palette refresh failed: " + t);
                                }
                            }
                        });
            } catch (Throwable t) {
                XposedBridge.log(TAG + "skip Application#attach: " + t);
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
