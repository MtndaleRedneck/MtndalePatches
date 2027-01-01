package app.mtndalepatches.extension.swiftkey;

import app.mtndalepatches.extension.settings.Failures;
import java.util.ArrayList;
import java.util.List;
import android.app.Application;
import android.content.Context;
import app.mtndalepatches.extension.settings.PatchFeatures;

/**
 * Switches read by code added to SwiftKey. Off means SwiftKey behaves as it always has. All start off except the
 * two that let the clipboard open in password fields and private tabs.
 */
public final class Switches {
    private Switches() {}

    private static Context application() {
        try {
            return (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            Failures.log(unavailable);
            return null;
        }
    }

    private static boolean on(String key) {
        Context context = application();
        return context != null && PatchPreferences.get(context).getBoolean(key, false);
    }

    /** On unless switched off, and only where its patch is installed, since without it there is no switch. */
    public static boolean toolbarInPasswordFields() {
        Context context = application();
        return context != null && PatchFeatures.installed(context, PatchFeatures.SWIFTKEY_PASSWORD)
                && PatchPreferences.enabled(context, PatchPreferences.PASSWORD_TOOLBAR);
    }

    /** Whether the clipboard shortcuts work in fields that ask the keyboard not to learn, such as private tabs. */
    static boolean clipboardInPrivateTabs() {
        Context context = application();
        return context != null && PatchPreferences.enabled(context, PatchPreferences.PRIVATE_TABS);
    }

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
        Context context = application();
        if (context == null) return;
        if (PatchFeatures.installed(context, PatchFeatures.SWIFTKEY_PANEL) && on(PatchPreferences.HIDE_STICKERS)) {
            allowed.remove(Integer.valueOf(5));
        }
        // The rest belongs to Toolbar components, which the emoji panel does not need.
        if (!PatchFeatures.installed(context, PatchFeatures.SWIFTKEY_UNDO_REDO)) return;
        UndoRedo.filter(allowed);
        // These three start hidden: 10 is Translator, 45 Rewards and 29 the writing assistant.
        hide(allowed, 10, PatchPreferences.HIDE_TRANSLATOR);
        hide(allowed, 45, PatchPreferences.HIDE_REWARDS);
        hide(allowed, 29, PatchPreferences.HIDE_WRITING_ASSISTANT);
    }

    private static void hide(List<?> allowed, int id, String key) {
        Context context = application();
        if (context != null && PatchPreferences.enabled(context, key)) allowed.remove(Integer.valueOf(id));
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
            Failures.log(failure);
        }
    }
}
