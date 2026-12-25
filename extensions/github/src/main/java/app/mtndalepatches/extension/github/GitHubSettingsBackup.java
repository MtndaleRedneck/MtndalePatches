package app.mtndalepatches.extension.github;

import app.mtndalepatches.extension.settings.BackupOptions;
import app.mtndalepatches.extension.settings.SettingsBackupActivity;

public final class GitHubSettingsBackup extends SettingsBackupActivity {
    @Override protected boolean darkMode() { return LocalOptions.darkMode(this); }
    @Override protected String targetApp() { return "GitHub"; }
    @Override protected BackupOptions loadOptions() { return LocalOptions.backup(this); }
    @Override protected String optionLabel(String key) { for (app.fakh.extension.shared.Features.Feature feature : app.fakh.extension.shared.Features.all()) {
            if (feature.id.equals(key)) return feature.title;
        }
        return "Dim read notifications"; }
}
