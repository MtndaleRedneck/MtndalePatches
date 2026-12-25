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
        if (LocalOptions.HOME_LAYOUT.equals(key)) return "Home page layout";
        if (LocalOptions.HIDE_HOME.equals(key)) return "Hide Favorites and Shortcuts";
        if (LocalOptions.REPO_ZOOM.equals(key)) return "Zoom repository images";
        if (LocalOptions.HAPTICS.equals(key)) return "Haptic feedback";
        return "Dim read notifications"; }
}
