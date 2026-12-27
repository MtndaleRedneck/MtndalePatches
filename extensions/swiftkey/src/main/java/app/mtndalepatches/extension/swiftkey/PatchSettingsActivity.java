package app.mtndalepatches.extension.swiftkey;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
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

    static final String VOICE = "Voice typing";
    private static final int ASK_HELPER = 4611;
    private static final int ASK_REMOVE = 4612;
    private static final String HELPER_DOWNLOAD = "https://github.com/MtndaleRedneck/MtndaleVoice/releases/latest";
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
        boolean voice = PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_VOICE);
        String folder = folder();
        if (folder == null) {
            if (voice) folder(VOICE);
            if (saveWord) toggle("Save word", "Hold a suggestion to save or remove the word.", PatchPreferences.SAVE_WORD, false);
            if (panel) toggle("Undo and redo", "Two buttons in the toolbar.", PatchPreferences.UNDO_REDO, true);
            if (clipboard || password) folder(CLIPBOARD);
            if (panel) folder(PANEL);
            if (ai || telemetry) folder(AI);
        } else if (folder.equals(CLIPBOARD)) {
            if (clipboard) {
                toggle("Suggestion bar", "Tap the icon beside the suggestions.", PatchPreferences.SUGGESTION_CLIPBOARD, true);
                toggle("Emoji key", "Hold the emoji key to open the clipboard.", PatchPreferences.EMOJI_HOLD, true);
                toggle("Hide Syncing ON", "Remove the sync row at the top of the clipboard.", PatchPreferences.HIDE_SYNC_ROW, true);
                toggle("Back to keyboard", "Back returns to the main keyboard from emoji, GIF, clipboard, and other panels.", PatchPreferences.BACK_CLOSES_CLIPBOARD, true);
            }
            if (password) toggle("Password fields", "Show the toolbar and clipboard in password fields.", PatchPreferences.PASSWORD_TOOLBAR, false);
        } else if (folder.equals(VOICE)) {
            if (voice) voiceRows();
        } else if (folder.equals(PANEL)) {
            toggle("Combined emoji tab", "Guesses, locked, then recent. Hold any emoji to lock it there.", PatchPreferences.COMBINED_EMOJI, false);
            toggle("Hide stickers", "Remove stickers from the emoji panel and toolbar.", PatchPreferences.HIDE_STICKERS, false);
            toggle("Hide camera", "Remove the camera from the emoji panel.", PatchPreferences.HIDE_CAMERA, false);
        } else {
            if (ai) toggle("Hide AI extras", "Keep predictions and autocorrect.", PatchPreferences.HIDE_AI_EXTRAS, true);
            if (telemetry) toggle("Turn off usage telemetry", "Stop SwiftKey sending usage data.", PatchPreferences.TELEMETRY_OFF, false);
        }
    }

    /** What the helper says about itself; null when it is not installed. */
    private Bundle helper() {
        if (!VoiceRoute.available(this)) return null;
        try {
            return getContentResolver().call(Uri.parse("content://" + VoiceRoute.HELPER + ".status"), "status", null, null);
        } catch (RuntimeException missing) {
            return null;
        }
    }

    private void askHelper(String model, boolean download, boolean mic) {
        askHelper(model, download, mic, false);
    }

    private void askHelper(String model, boolean download, boolean mic, boolean revoke) {
        if (!VoiceRoute.available(this)) {
            Toast.makeText(this, "Mtndale Voice is not installed.", Toast.LENGTH_SHORT).show();
            redraw();
            return;
        }
        Intent intent = new Intent().setClassName(VoiceRoute.HELPER, VoiceRoute.HELPER + ".SetupActivity")
                .putExtra("download", download).putExtra("mic", mic).putExtra("revoke", revoke);
        if (model != null) intent.putExtra("model", model);
        try {
            startActivityForResult(intent, revoke ? ASK_REMOVE : ASK_HELPER);
        } catch (RuntimeException missing) {
            Toast.makeText(this, "Mtndale Voice is not installed.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        // The page shows what the helper now says; this only explains why the row is still there.
        if (request == ASK_REMOVE && result != RESULT_OK) {
            Toast.makeText(this, "Permission not removed. Try again.", Toast.LENGTH_LONG).show();
        }
    }

    private void voiceRows() {
        Bundle state = helper();
        if (state == null) {
            choiceRow("Install Mtndale Voice", "The small helper that does the typing on your phone.", () ->
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(HELPER_DOWNLOAD))));
        } else if (!state.getBoolean("allowed")) {
            choiceRow("Allow this keyboard", "Mtndale Voice asks once before it types for a keyboard.",
                    () -> askHelper(null, false, false));
        } else {
            String picked = state.getString("model", "parakeet");
            String downloading = state.getString("downloading");
            section("VOICE MODEL");
            modelRow("Parakeet", "parakeet", picked, state.getBoolean("parakeet"));
            modelRow("Cohere", "cohere", picked, state.getBoolean("cohere"));
            if (downloading != null) {
                note("Downloading " + state.getInt("percent") + "%", "You can leave this page.");
                content.removeCallbacks(poll);
                content.postDelayed(poll, 2000);
            } else if (!state.getBoolean(picked)) {
                choiceRow("Download voice model", picked.equals("cohere") ? "955 MB, once. Use Wi-Fi." : "661 MB, once. Use Wi-Fi.",
                        () -> askHelper(picked, true, true));
            }
            if (state.getBoolean("failed")) note("Download failed", "Check the connection and tap Download again.");
            choiceRow("Remove this keyboard's permission", "Mtndale Voice stops typing for it until you allow it again.",
                    () -> askHelper(null, false, false, true));
            if (!state.getBoolean("mic")) {
                choiceRow("Allow microphone", "Mtndale Voice needs it to hear you.", () -> askHelper(null, false, true));
            }
        }
    }

    /** One timer, however often the page is redrawn. */
    private final Runnable poll = () -> { if (!isFinishing()) redraw(); };

    private void modelRow(String name, String id, String picked, boolean ready) {
        radio(name + (ready ? "" : " (not downloaded)"), id.equals(picked), () -> askHelper(id, false, false));
    }

    @Override protected void onPause() {
        if (content != null) content.removeCallbacks(poll);
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (VOICE.equals(folder())) redraw();
    }
}
