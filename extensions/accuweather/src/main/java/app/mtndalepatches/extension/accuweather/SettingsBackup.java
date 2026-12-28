package app.mtndalepatches.extension.accuweather;

import app.mtndalepatches.extension.settings.BackupOptions;
import app.mtndalepatches.extension.settings.SettingsBackupActivity;

public final class SettingsBackup extends SettingsBackupActivity {
    @Override protected boolean darkMode() { return Options.store(this).getBoolean(Options.SETTINGS_DARK, true); }
    @Override protected String targetApp() { return "AccuWeather"; }
    @Override protected BackupOptions loadOptions() { return new BackupOptions(Options.store(this), Options.defaults(this)); }
    @Override protected String optionLabel(String key) {
        for (String[] item : Options.SWITCHES) if (item[1].equals(key)) return item[2];
        return key;
    }
}
