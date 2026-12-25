package app.mtndalepatches.extension.github;

import android.content.Context;
import android.content.SharedPreferences;
import app.mtndalepatches.extension.settings.BackupOptions;
import app.mtndalepatches.extension.settings.PatchFeatures;
import java.util.Collections;

/** Reads the option owned by the native settings screen. Does not touch account preferences. */
public final class LocalOptions {
    private static final String STORE = "settings_preferences";
    private static final String DIM_READ = "mtndale_dim_read_notifications";
    private static volatile SharedPreferences options;

    private LocalOptions() {}

    public static void initialize(Context context) {
        options = context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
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
