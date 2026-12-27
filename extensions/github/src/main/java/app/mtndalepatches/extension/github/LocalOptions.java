package app.mtndalepatches.extension.github;

import app.mtndalepatches.extension.settings.Failures;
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
    public static boolean darkMode(Context context) {
        Object theme = store(context).getAll().get("key_dark_mode");
        if ("dark".equals(theme)) return true;
        if ("light".equals(theme)) return false;
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    static BackupOptions backup(Context context) {
        SharedPreferences store = context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        Map<String, Boolean> options = new LinkedHashMap<>();
        if (PatchFeatures.installed(context, PatchFeatures.GITHUB_DIM)) options.put(DIM_READ, false);
        boolean home = PatchFeatures.installed(context, PatchFeatures.GITHUB_HOME);
        if (home) {
            // Until the new switch is touched, the old hide switch decides it, and exports say so.
            options.put(HOME_LAYOUT, Boolean.TRUE.equals(store.getAll().get(HIDE_HOME)));
            options.put(HIDE_HOME, false);
        }
        if (PatchFeatures.installed(context, PatchFeatures.GITHUB_ZOOM)) options.put(REPO_ZOOM, false);
        options.put(HAPTICS, false);
        for (Features.Feature feature : Features.all()) {
            if (!MaterialYou.chooses(feature.id)) options.put(feature.id, false);
        }
        // Files saved while the landscape bar position existed still import.
        if (!home) return new BackupOptions(store, options).removed("fakh_nav_right");
        return new BackupOptions(store, options, java.util.Collections.singleton(HIDE_HOME))
                .retired(HIDE_HOME, HOME_LAYOUT, HomeLayout.HIDDEN).removed("fakh_nav_right");
    }

    private static final String BOLD = "\u2063";

    /** Marks an unread notification's title, which the title text then draws in bold. */
    public static String inboxTitle(String title, boolean unread) {
        return unread && dimReadNotifications() ? BOLD + title : title;
    }

    public static boolean boldTitle(String title) {
        return title.startsWith(BOLD);
    }

    public static boolean dimReadNotifications() {
        SharedPreferences preferences = options;
        if (preferences == null) return false;
        try {
            return preferences.getBoolean(DIM_READ, false);
        } catch (ClassCastException badStoredType) {
            Failures.log(badStoredType);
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
            Failures.log(badStoredType);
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
            Failures.log(badStoredType);
            return false;
        }
    }
}
