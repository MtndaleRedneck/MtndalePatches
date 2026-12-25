package app.mtndalepatches.extension.swiftkey;

import java.util.ArrayList;
import java.util.List;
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
        String name = ((Enum<?>) panelTab).name();
        return "STICKER".equals(name) && on(PatchPreferences.HIDE_STICKERS)
                || "CAMERA".equals(name) && on(PatchPreferences.HIDE_CAMERA);
    }

    /** 28 is the sticker gallery, 41 sticker creation and 42 the camera. */
    private static boolean featureHidden(int id) {
        return (id == 28 || id == 41) && on(PatchPreferences.HIDE_STICKERS)
                || id == 42 && on(PatchPreferences.HIDE_CAMERA);
    }

    /** The tab to ask for: the given one, or emoji (3) when the given one is switched off. */
    public static int visibleFeature(int id) {
        return featureHidden(id) ? 3 : id;
    }

    /** The row above the panel without the switched-off tabs. Its ids are SwiftKey's toolbar item ids. */
    public static List<Object> hubItems(List<?> items, int selected) {
        List<Object> shown = new ArrayList<>(items.size());
        for (Object item : items) {
            int id = ((Number) item).intValue();
            if (!featureHidden(id) || id == selected) shown.add(item);
        }
        return shown;
    }

    /** Takes the Stickers button, toolbar item 5, out of the buttons the toolbar may show. */
    public static void toolbarItems(List<?> allowed) {
        if (on(PatchPreferences.HIDE_STICKERS)) allowed.remove(Integer.valueOf(5));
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
