package app.mtndalepatches.extension.github;

import android.content.Context;
import android.content.Intent;
import app.mtndalepatches.extension.settings.BackupOptions;
import app.mtndalepatches.extension.settings.SettingsBackupActivity;

public final class GitHubSettingsBackup extends SettingsBackupActivity {
    public static Intent entry(Context context) { return new Intent(context, GitHubSettingsBackup.class); }
    @Override protected String targetApp() { return "GitHub"; }
    @Override protected BackupOptions loadOptions() { return LocalOptions.backup(this); }
    @Override protected String optionLabel(String key) { return "Dim read notifications"; }
    @Override protected String successMessage() { return "Settings restored. Reopen GitHub Settings to refresh its switches."; }
}
