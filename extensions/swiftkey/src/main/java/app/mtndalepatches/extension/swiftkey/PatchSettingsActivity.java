package app.mtndalepatches.extension.swiftkey;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.View;
import app.mtndalepatches.extension.settings.PatchFeatures;
import app.mtndalepatches.extension.settings.PatchSettingsBase;

public final class PatchSettingsActivity extends PatchSettingsBase {
    @Override protected String appName() { return "SwiftKey"; }
    @Override protected void buzz(View pressed) { ClipboardShortcuts.vibrateLikeAKey(pressed); }
    @Override protected SharedPreferences preferences() { return PatchPreferences.get(this); }
    @Override protected boolean darkMode() {
        return PatchPreferences.get(this).getBoolean(PatchPreferences.SETTINGS_DARK,
            (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
    }
    @Override protected Runnable appearanceToggle() {
        return () -> preferences().edit().putBoolean(PatchPreferences.SETTINGS_DARK, !dark).apply();
    }
    @Override protected Intent backupIntent() { return new Intent(this, SwiftKeySettingsBackup.class); }
    private static final String FOLDER = "folder";
    private static final String CLIPBOARD = "Clipboard shortcuts";
    private static final String AI = "AI and privacy";
    private static final String PANEL = "Emoji panel";

    private String folder() { return getIntent().getStringExtra(FOLDER); }
    @Override protected String title() { return folder() == null ? TITLE : folder(); }
    @Override protected boolean header() { return folder() == null; }
    private void folder(String name) {
        folderRow(name, () -> startActivity(new Intent(this, PatchSettingsActivity.class).putExtra(FOLDER, name)));
    }

    @Override protected void featureSections() {
        boolean clipboard = PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_CLIPBOARD);
        boolean password = PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_PASSWORD);
        boolean ai = PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_AI);
        boolean telemetry = PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_TELEMETRY);
        boolean panel = PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_PANEL);
        boolean saveWord = PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_SAVE_WORD);
        String folder = folder();
        if (folder == null) {
            if (saveWord) toggle("Save word", "Hold a suggestion to save or remove the word.", PatchPreferences.SAVE_WORD, false);
            if (panel) toggle("Undo and redo", "Two buttons in the toolbar.", PatchPreferences.UNDO_REDO, true);
            if (clipboard || password) folder(CLIPBOARD);
            if (panel) folder(PANEL);
            if (ai || telemetry) folder(AI);
        } else if (folder.equals(CLIPBOARD)) {
            if (clipboard) {
                toggle("Suggestion bar", "Tap the icon beside the suggestions.", PatchPreferences.SUGGESTION_CLIPBOARD, true);
                toggle("Emoji key", "Hold the emoji key to open the clipboard.", PatchPreferences.EMOJI_HOLD, true);
                toggle("GIF tab", "Tap the icon at the top of the GIF tab.", PatchPreferences.PANEL_CLIPBOARD, false);
                toggle("Hide Syncing ON", "Remove the sync row at the top of the clipboard.", PatchPreferences.HIDE_SYNC_ROW, true);
                toggle("Back to keyboard", "Back returns to the main keyboard from emoji, GIF, clipboard, and other panels.", PatchPreferences.BACK_CLOSES_CLIPBOARD, true);
            }
            if (password) toggle("Password fields", "Show the toolbar and clipboard in password fields.", PatchPreferences.PASSWORD_TOOLBAR, false);
        } else if (folder.equals(PANEL)) {
            toggle("Combined emoji tab", "Guesses, locked, then recent. Hold any emoji to lock it there.", PatchPreferences.COMBINED_EMOJI, false);
            toggle("Hide stickers", "Remove stickers from the emoji panel and toolbar.", PatchPreferences.HIDE_STICKERS, false);
            toggle("Hide camera", "Remove the camera from the emoji panel.", PatchPreferences.HIDE_CAMERA, false);
        } else {
            if (ai) toggle("Hide AI extras", "Keep predictions and autocorrect.", PatchPreferences.HIDE_AI_EXTRAS, true);
            if (telemetry) toggle("Turn off usage telemetry", "Stop SwiftKey sending usage data.", PatchPreferences.TELEMETRY_OFF, false);
        }
    }
}
