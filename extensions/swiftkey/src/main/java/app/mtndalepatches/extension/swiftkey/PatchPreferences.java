package app.mtndalepatches.extension.swiftkey;

import android.content.Context;
import android.content.SharedPreferences;

final class PatchPreferences {
    static final String SUGGESTION_CLIPBOARD = "suggestion_clipboard";
    static final String EMOJI_HOLD = "emoji_hold";
    static final String HIDE_AI_EXTRAS = "hide_ai_extras";
    static final String SETTINGS_DARK = "settings_dark";

    private PatchPreferences() {}

    static SharedPreferences get(Context context) {
        return context.getSharedPreferences("mtndale_swiftkey_settings", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context, String key) {
        return get(context).getBoolean(key, true);
    }
}
