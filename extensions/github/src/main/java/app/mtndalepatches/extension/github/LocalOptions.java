package app.mtndalepatches.extension.github;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import app.mtndalepatches.extension.settings.BackupOptions;
import app.mtndalepatches.extension.settings.PatchFeatures;
import app.fakh.extension.github.MaterialYou;
import app.fakh.extension.shared.Features;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reads the option shown on the Mtndale Patches screen. Does not touch account preferences. */
public final class LocalOptions {
    private static final String STORE = "settings_preferences";
    static final String HIDE_HOME = "mtndale_hide_home_sections";
    static final String HOME_LAYOUT = "mtndale_home_layout";
    static final String HAPTICS = "mtndale_haptics";
    static final String REPO_ZOOM = "mtndale_repository_zoom";
    static final String DIM_READ = "mtndale_dim_read_notifications";
    private static volatile SharedPreferences options;

    private LocalOptions() {}

    public static void initialize(Context context) {
        options = context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        if (context instanceof android.app.Application) {
            app.fakh.extension.github.ProfileAvatar.watch((android.app.Application) context);
            Haptics.watch((android.app.Application) context);
        }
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
        Map<String, Boolean> options = new LinkedHashMap<>();
        if (PatchFeatures.installed(context, PatchFeatures.GITHUB_DIM)) options.put(DIM_READ, false);
        if (PatchFeatures.installed(context, PatchFeatures.GITHUB_HOME)) options.put(HOME_LAYOUT, false);
        if (PatchFeatures.installed(context, PatchFeatures.GITHUB_ZOOM)) options.put(REPO_ZOOM, false);
        options.put(HAPTICS, false);
        for (Features.Feature feature : Features.all()) {
            if (!MaterialYou.chooses(feature.id)) options.put(feature.id, false);
        }
        return new BackupOptions(store, options);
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

    /** Whether Home page layout is on. Someone who had the older hide switch on starts with it on. */
    public static boolean homeLayout() {
        SharedPreferences preferences = options;
        if (preferences == null) return false;
        try {
            return preferences.getBoolean(HOME_LAYOUT, preferences.getBoolean(HIDE_HOME, false));
        } catch (ClassCastException badStoredType) {
            return false;
        }
    }

    static boolean haptics() { return on(HAPTICS); }

    static SharedPreferences preferences() { return options; }

    public static boolean repositoryZoom() { return on(REPO_ZOOM); }

    private static boolean on(String key) {
        SharedPreferences preferences = options;
        if (preferences == null) return false;
        try {
            return preferences.getBoolean(key, false);
        } catch (ClassCastException badStoredType) {
            return false;
        }
    }
}
