package app.mtndalepatches.extension.accuweather;

import android.content.Intent;
import android.content.SharedPreferences;
import app.mtndalepatches.extension.settings.PatchSettingsBase;

/** The Mtndale Patches screen of AccuWeather and its folders. */
public final class PatchSettings extends PatchSettingsBase {
    private static final String FOLDER = "folder";

    private String folder() { return reading() != null || searching() ? reading() : getIntent().getStringExtra(FOLDER); }
    private Intent here() { return new Intent(this, PatchSettings.class); }

    @Override protected String appName() { return "AccuWeather"; }
    @Override protected SharedPreferences preferences() { return Options.store(this); }
    @Override protected java.util.Set<String> switchKeys() {
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (String[] item : Options.SWITCHES) keys.add(item[1]);
        keys.add(Options.SETTINGS_DARK);
        return keys;
    }
    @Override protected boolean darkMode() { return Options.store(this).getBoolean(Options.SETTINGS_DARK, true); }
    @Override protected Runnable appearanceToggle() {
        return () -> preferences().edit().putBoolean(Options.SETTINGS_DARK, !dark).apply();
    }
    @Override protected Intent backupIntent() { return new Intent(this, SettingsBackup.class); }
    @Override protected boolean searching() { return getIntent().getBooleanExtra("search", false); }
    @Override protected Intent searchIntent() { return here().putExtra("search", true); }
    @Override protected void openFolder(String folder) { startActivity(here().putExtra(FOLDER, folder)); }
    @Override protected String title() { return searching() ? "Search" : folder() == null ? TITLE : folder(); }
    @Override protected boolean header() { return folder() == null; }

    @Override protected void featureSections() {
        String folder = folder();
        String last = null;
        for (String[] item : Options.available(this)) {
            if (folder == null) {
                if (!item[0].equals(last)) {
                    String name = last = item[0];
                    folderRow(name, () -> openFolder(name));
                }
            } else if (item[0].equals(folder)) {
                String key = item[1];
                toggle(item[2], item[3], preferences().getBoolean(key, true),
                        on -> preferences().edit().putBoolean(key, on).apply());
            }
        }
    }
}
