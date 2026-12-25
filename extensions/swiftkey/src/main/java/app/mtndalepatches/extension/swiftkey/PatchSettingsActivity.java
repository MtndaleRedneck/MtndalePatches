package app.mtndalepatches.extension.swiftkey;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import app.mtndalepatches.extension.settings.PatchFeatures;
import app.mtndalepatches.extension.settings.PatchSettingsBase;

public final class PatchSettingsActivity extends PatchSettingsBase {
    @Override protected String appName() { return "SwiftKey"; }
    @Override protected SharedPreferences preferences() { return PatchPreferences.get(this); }
    @Override protected boolean darkMode() {
        return PatchPreferences.get(this).getBoolean(PatchPreferences.SETTINGS_DARK,
            (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
    }
    @Override protected Runnable appearanceToggle() {
        return () -> preferences().edit().putBoolean(PatchPreferences.SETTINGS_DARK, !dark).apply();
    }
    @Override protected Intent backupIntent() { return new Intent(this, SwiftKeySettingsBackup.class); }
    @Override protected void featureSections() {
        if (PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_CLIPBOARD)) {
            section("Clipboard shortcuts");
            toggle("Suggestion bar", "Tap the icon beside the suggestions.", PatchPreferences.SUGGESTION_CLIPBOARD, true);
            toggle("Emoji key", "Hold the emoji key to open the clipboard.", PatchPreferences.EMOJI_HOLD, true);
            divider();
        }
        section("AI and privacy");
        if (PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_AI)) {
            toggle("Hide AI extras", "Keep predictions and autocorrect.", PatchPreferences.HIDE_AI_EXTRAS, true);
        }
        note("Usage telemetry", "Telemetry changes are not active in this preview.");
        divider();
    }
}
