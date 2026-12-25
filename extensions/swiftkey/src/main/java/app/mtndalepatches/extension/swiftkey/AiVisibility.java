package app.mtndalepatches.extension.swiftkey;

import android.content.Context;

/** Additional visibility veto for optional services, never an eligibility bypass. */
public final class AiVisibility {
    private static volatile Context appBase;
    private AiVisibility() {}

    public static void attach(Context base) {
        appBase = base;
    }

    public static boolean mayShow(boolean stockAllowed) {
        return stockAllowed && !hideExtras();
    }

    public static boolean hideFromSettings(boolean stockHidden) {
        return stockHidden || hideExtras();
    }

    public static boolean hideExtras() {
        Context context = appBase;
        try {
            return context != null && PatchPreferences.enabled(context, PatchPreferences.HIDE_AI_EXTRAS);
        } catch (IllegalStateException ignored) {
            // Credential-protected settings are unavailable before unlock.
            return true;
        }
    }
}
