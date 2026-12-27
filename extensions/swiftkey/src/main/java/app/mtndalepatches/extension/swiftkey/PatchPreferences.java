package app.mtndalepatches.extension.swiftkey;

import android.content.Context;
import android.content.SharedPreferences;

final class PatchPreferences {
    static final String SUGGESTION_CLIPBOARD = "suggestion_clipboard";
    static final String EMOJI_HOLD = "emoji_hold";
    static final String HIDE_AI_EXTRAS = "hide_ai_extras";
    static final String PASSWORD_TOOLBAR = "password_toolbar";
    static final String TELEMETRY_OFF = "telemetry_off";
    static final String HIDE_SYNC_ROW = "hide_sync_row";
    static final String SETTINGS_DARK = "settings_dark";
    static final String PANEL_CLIPBOARD = "panel_clipboard";
    static final String BACK_CLOSES_CLIPBOARD = "back_closes_clipboard";
    static final String HIDE_STICKERS = "hide_stickers";
    static final String HIDE_CAMERA = "hide_camera";

    static final String COMBINED_EMOJI = "combined_emoji";
    static final String SAVE_WORD = "save_word";

    private PatchPreferences() {}

    static SharedPreferences get(Context context) {
        return context.getSharedPreferences("mtndale_swiftkey_settings", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context, String key) {
        return get(context).getBoolean(key, true);
    }
}
