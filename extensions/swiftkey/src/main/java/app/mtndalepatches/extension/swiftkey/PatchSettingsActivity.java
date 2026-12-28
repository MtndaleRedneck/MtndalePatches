package app.mtndalepatches.extension.swiftkey;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import app.mtndalepatches.extension.swiftkey.voice.DownloadService;
import app.mtndalepatches.extension.swiftkey.voice.Store;
import android.net.Uri;
import android.widget.TextView;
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

    static final String VOICE = "Better voice typing";
    private static final int ASK_DOWNLOAD = 4612;
    private static final String PARAKEET_PAGE = "https://huggingface.co/nvidia/parakeet-tdt-0.6b-v2";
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

    /** Reading text spaced like the rows around it: a note without its title, a size up. */
    private void reading(String text) {
        note("", text);
        content.getChildAt(content.getChildCount() - 2).setVisibility(View.GONE);
        TextView body = (TextView) content.getChildAt(content.getChildCount() - 1);
        body.setTextSize(13);
        int space = Math.round(getResources().getDisplayMetrics().density * 12);
        body.setPadding(0, space, 0, space);
    }

    private void voiceRows() {
        toggle("Use Better voice typing", "Off uses SwiftKey's own voice typing.", Store.on(this),
                on -> {
                    boolean changed = Store.setOn(this, on);
                    if (Store.on(this)) VoiceNames.due();
                    else VoiceNames.forget(this);
                    if (changed) return;
                    Toast.makeText(this, "Couldn't change it. Check free storage and try again.", Toast.LENGTH_LONG).show();
                    recreate();
                });
        reading("SwiftKey's built-in voice typing sends your voice to Google. This "
                + "replaces it with a more modern speech-to-text model that runs on your phone, cleans up your text "
                + "and adds proper punctuation. After a one-time download, it works offline and your voice is not "
                + "sent anywhere.");
        section("VOICE MODEL");
        String model = Store.model(this);
        String downloading = DownloadService.running();
        boolean downloaded = Store.ready(this, model);
        choiceRow("Parakeet (661 MB" + (downloaded ? ", downloaded)" : ")"), "Made by NVIDIA. Uses your SwiftKey "
                + "learned words. English only. Tap to visit NVIDIA's page.", () -> open(PARAKEET_PAGE));
        if (downloading != null) {
            note("Downloading Parakeet " + DownloadService.percent() + "%", "You can leave this page.");
            content.removeCallbacks(poll);
            content.postDelayed(poll, 2000);
        } else if (!downloaded) {
            choiceRow("Download Parakeet", "661 MB, one-time download. Wi-Fi recommended.", this::askDownload);
        }
        if (DownloadService.failed()) note("Download failed", "Check your connection, then tap Download again.");
    }

    private void open(String page) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(page)).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (RuntimeException unavailable) {
            Toast.makeText(this, "No app can open this page.", Toast.LENGTH_SHORT).show();
        }
    }

    /** The download shows its progress in a notification, so Android 13 and later asks for that first. */
    private void askDownload() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, ASK_DOWNLOAD);
        } else download();
    }

    private void download() {
        Intent intent = new Intent(this, DownloadService.class).putExtra("model", Store.model(this));
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
            else startService(intent);
        } catch (RuntimeException refused) {
            Toast.makeText(this, "The download could not start. Try again.", Toast.LENGTH_LONG).show();
        }
        // The service has not run yet; the page is drawn again shortly after.
        if (content != null) content.postDelayed(poll, 500);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        // The download starts whether or not its notification was allowed.
        if (request == ASK_DOWNLOAD) download();
    }

    /** One timer, however often the page is redrawn. */
    private final Runnable poll = () -> { if (!isFinishing()) redraw(); };

    @Override protected void onPause() {
        if (content != null) content.removeCallbacks(poll);
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (VOICE.equals(folder())) redraw();
    }
}
