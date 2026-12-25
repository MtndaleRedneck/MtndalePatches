package app.mtndalepatches.extension.swiftkey;

import android.app.Application;
import android.content.Context;

/** Switches read by code added to SwiftKey. All start off, and off means SwiftKey behaves as it always has. */
public final class Switches {
    private Switches() {}

    private static boolean on(String key) {
        try {
            Context context = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            return context != null && PatchPreferences.get(context).getBoolean(key, false);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return false;
        }
    }

    public static boolean toolbarInPasswordFields() { return on(PatchPreferences.PASSWORD_TOOLBAR); }

    public static boolean telemetryOff() { return on(PatchPreferences.TELEMETRY_OFF); }

    /** Whether a tab of the emoji panel is switched off. */
    public static boolean tabHidden(Object panelTab) {
        Enum<?> tab = (Enum<?>) panelTab;
        return "STICKER".equals(tab.name()) && on(PatchPreferences.HIDE_STICKERS)
                || "CAMERA".equals(tab.name()) && on(PatchPreferences.HIDE_CAMERA);
    }

    /** The tab to open: the asked one, or emoji when the asked one is switched off. */
    public static Enum<?> visibleTab(Enum<?> tab) {
        if (!tabHidden(tab)) return tab;
        for (Enum<?> other : tab.getDeclaringClass().getEnumConstants()) {
            if ("EMOJI".equals(other.name())) return other;
        }
        return tab;
    }

    /** Takes the place of the app's one call that starts the Adjust tracking kit. */
    public static void startAdjust(Object config) {
        if (telemetryOff()) return;
        try {
            Class.forName("com.adjust.sdk.Adjust").getMethod("initSdk", Class.forName("com.adjust.sdk.AdjustConfig"))
                    .invoke(null, config);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            android.util.Log.w("Mtndale", "Adjust did not start", failure);
        }
    }
}
