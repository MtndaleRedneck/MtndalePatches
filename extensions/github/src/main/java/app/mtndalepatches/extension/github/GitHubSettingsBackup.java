package app.mtndalepatches.extension.github;

import app.mtndalepatches.extension.settings.BackupOptions;
import app.mtndalepatches.extension.settings.SettingsBackupActivity;

public final class GitHubSettingsBackup extends SettingsBackupActivity {
    @Override protected boolean darkMode() { return LocalOptions.darkMode(this); }
    @Override protected String targetApp() { return "GitHub"; }
    @Override protected BackupOptions loadOptions() { return LocalOptions.backup(this); }
    @Override protected String optionLabel(String key) { return "Dim read notifications"; }
}
