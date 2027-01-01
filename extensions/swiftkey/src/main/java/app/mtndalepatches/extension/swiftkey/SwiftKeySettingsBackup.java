package app.mtndalepatches.extension.swiftkey;

import android.view.View;
import app.mtndalepatches.extension.settings.BackupOptions;
import app.mtndalepatches.extension.settings.PatchFeatures;
import java.util.Collections;
import app.mtndalepatches.extension.settings.SettingsBackupActivity;
import java.util.LinkedHashMap;
import java.util.Map;

public final class SwiftKeySettingsBackup extends SettingsBackupActivity {
    @Override protected String targetApp() { return "SwiftKey"; }
    @Override protected void buzz(View pressed) { ClipboardShortcuts.vibrateLikeAKey(pressed); }
    @Override protected boolean darkMode() {
        return PatchPreferences.get(this).getBoolean(PatchPreferences.SETTINGS_DARK, super.darkMode());
    }
    @Override protected BackupOptions loadOptions() {
        Map<String, Boolean> defaults = new LinkedHashMap<>();
        if (PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_CLIPBOARD)) {
            defaults.put(PatchPreferences.SUGGESTION_CLIPBOARD, true);
            defaults.put(PatchPreferences.EMOJI_HOLD, true);
            defaults.put(PatchPreferences.HIDE_SYNC_ROW, true);
            defaults.put(PatchPreferences.BACK_CLOSES_CLIPBOARD, true);
            defaults.put(PatchPreferences.PRIVATE_TABS, true);
        }
        if (PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_AI)) defaults.put(PatchPreferences.HIDE_AI_EXTRAS, true);
        if (PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_PASSWORD)) defaults.put(PatchPreferences.PASSWORD_TOOLBAR, true);
        if (PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_TELEMETRY)) defaults.put(PatchPreferences.TELEMETRY_OFF, false);
        if (PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_PANEL)) {
            defaults.put(PatchPreferences.COMBINED_EMOJI, false);
            defaults.put(PatchPreferences.HIDE_STICKERS, false);
            defaults.put(PatchPreferences.HIDE_CAMERA, false);
        }
        if (PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_SAVE_WORD)) defaults.put(PatchPreferences.SAVE_WORD, false);
        defaults.put(PatchPreferences.SETTINGS_DARK, super.darkMode());
        // The GIF tab clipboard is gone; files saved while it existed still import.
        return new BackupOptions(PatchPreferences.get(this), defaults, Collections.singleton(PatchPreferences.SETTINGS_DARK))
            .removed("panel_clipboard");
    }
    @Override protected String optionLabel(String key) {
        switch (key) {
            case PatchPreferences.SUGGESTION_CLIPBOARD: return "Suggestion bar clipboard";
            case PatchPreferences.EMOJI_HOLD: return "Emoji key clipboard";
            case PatchPreferences.HIDE_SYNC_ROW: return "Hide Syncing ON";
            case PatchPreferences.HIDE_AI_EXTRAS: return "Hide AI extras";
            case PatchPreferences.BACK_CLOSES_CLIPBOARD: return "Back to keyboard";
            case PatchPreferences.PRIVATE_TABS: return "Clipboard in private tabs";
            case PatchPreferences.COMBINED_EMOJI: return "Combined emoji tab";
            case PatchPreferences.SAVE_WORD: return "Save word";
            case PatchPreferences.HIDE_STICKERS: return "Hide stickers";
            case PatchPreferences.HIDE_CAMERA: return "Hide camera";
            case PatchPreferences.PASSWORD_TOOLBAR: return "Toolbar in password fields";
            case PatchPreferences.TELEMETRY_OFF: return "Turn off usage telemetry";
            case PatchPreferences.SETTINGS_DARK: return "Dark settings appearance";
            default: throw new IllegalArgumentException();
        }
    }
}
