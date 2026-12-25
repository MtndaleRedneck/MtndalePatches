package app.mtndalepatches.extension.github;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import app.mtndalepatches.extension.settings.BackupOptions;
import app.mtndalepatches.extension.settings.PatchFeatures;
import java.util.Collections;

/** Reads the option shown on the Mtndale Patches screen. Does not touch account preferences. */
public final class LocalOptions {
    private static final String STORE = "settings_preferences";
    static final String DIM_READ = "mtndale_dim_read_notifications";
    private static volatile SharedPreferences options;

    private LocalOptions() {}

    public static void initialize(Context context) {
        options = context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    static SharedPreferences store(Context context) {
        return context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    /** Follows GitHub's own Theme choice, and the phone when that is "Follow system". */
    static boolean darkMode(Context context) {
        Object theme = store(context).getAll().get("key_dark_mode");
        if ("dark".equals(theme)) return true;
        if ("light".equals(theme)) return false;
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    static BackupOptions backup(Context context) {
        SharedPreferences store = context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        return new BackupOptions(store, PatchFeatures.installed(context, PatchFeatures.GITHUB_DIM)
            ? Collections.singletonMap(DIM_READ, false) : Collections.emptyMap());
    }

    public static boolean dimReadNotifications() {
        SharedPreferences preferences = options;
        if (preferences == null) return false;
        try {
            return preferences.getBoolean(DIM_READ, false);
        } catch (ClassCastException badStoredType) {
            return false;
        }
    }
}
