package io.github.qqmaterial3;

import de.robv.android.xposed.XSharedPreferences;

/** Settings read inside the hooked QQ process from the module app's prefs. */
final class ModulePrefs {
    private static final String MODULE_PACKAGE = "io.github.qqmaterial3";
    private static final String PREFS_NAME = "qqm3_settings";
    private static final Object LOCK = new Object();
    private static boolean loaded;
    private static volatile boolean monet = true;
    private static volatile boolean pageFade = true;
    private static volatile boolean sendButton = true;
    private static volatile boolean customColorEnabled = false;
    private static volatile int customColor = 0xFF6750A4;

    private ModulePrefs() {
    }

    static void reload() {
        synchronized (LOCK) {
            try {
                XSharedPreferences prefs = new XSharedPreferences(MODULE_PACKAGE, PREFS_NAME);
                prefs.reload();
                monet = prefs.getBoolean("monet", true);
                pageFade = prefs.getBoolean("page_fade", true);
                sendButton = prefs.getBoolean("send_button", true);
                customColorEnabled = prefs.getBoolean("custom_color_enabled", false);
                customColor = prefs.getInt("custom_color", 0xFF6750A4);
                loaded = true;
            } catch (Throwable ignored) {
                // Keep defaults.
            }
        }
    }

    private static void ensure() {
        if (!loaded) {
            reload();
        }
    }

    static boolean monet() {
        ensure();
        return monet;
    }

    static boolean pageFade() {
        ensure();
        return pageFade;
    }

    static boolean sendButton() {
        ensure();
        return sendButton;
    }

    static boolean customColorEnabled() {
        ensure();
        return customColorEnabled;
    }

    static int customColor() {
        ensure();
        return customColor;
    }
}
