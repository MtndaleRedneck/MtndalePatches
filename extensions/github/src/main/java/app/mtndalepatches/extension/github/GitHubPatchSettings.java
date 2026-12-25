package app.mtndalepatches.extension.github;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import app.mtndalepatches.extension.settings.PatchFeatures;
import app.mtndalepatches.extension.settings.PatchIcon;
import app.mtndalepatches.extension.settings.PatchSettingsBase;

public final class GitHubPatchSettings extends PatchSettingsBase {
    public static Intent entry(Context context) { return new Intent(context, GitHubPatchSettings.class); }
    public static Drawable icon(Context context) { return new PatchIcon(context.getResources().getDisplayMetrics().density); }
    @Override protected String appName() { return "GitHub"; }
    @Override protected SharedPreferences preferences() { return LocalOptions.store(this); }
    @Override protected boolean darkMode() { return LocalOptions.darkMode(this); }
    @Override protected Intent backupIntent() {
        return PatchFeatures.installed(this, PatchFeatures.GITHUB_BACKUP) ? new Intent(this, GitHubSettingsBackup.class) : null;
    }
    @Override protected void featureSections() {
        if (!PatchFeatures.installed(this, PatchFeatures.GITHUB_DIM)) return;
        section("Inbox and notifications");
        toggle("Dim read notifications", "Fade read notifications.", LocalOptions.DIM_READ, false);
        divider();
    }
}
