package app.mtndalepatches.extension.swiftkey;

import android.Manifest;
import android.content.Intent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import app.mtndalepatches.extension.swiftkey.voice.DownloadService;
import app.mtndalepatches.extension.swiftkey.voice.Store;
import app.mtndalepatches.extension.swiftkey.tidy.Cloudflare;
import app.mtndalepatches.extension.swiftkey.tidy.Connect;
import app.mtndalepatches.extension.swiftkey.tidy.ConnectService;
import app.mtndalepatches.extension.swiftkey.tidy.TidyUp;
import android.os.Handler;
import android.os.Looper;
import java.lang.ref.WeakReference;
import android.app.AlertDialog;
import app.mtndalepatches.extension.settings.DialogLook;
import android.net.Uri;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.view.ViewGroup;
import android.graphics.drawable.GradientDrawable;
import app.mtndalepatches.extension.settings.SettingsChevron;
import android.widget.Toast;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.View;
import app.mtndalepatches.extension.settings.PatchFeatures;
import app.mtndalepatches.extension.settings.PatchSettingsBase;

public final class PatchSettingsActivity extends PatchSettingsBase {
    /** Written by the Tidy up patch; without it there are no Tidy up rows and no sign-in. */
    private static final String TIDY_MARKER = "app.mtndalepatches.enabled.swiftkey.tidy";
    @Override protected String appName() { return "SwiftKey"; }
    @Override protected void buzz(View pressed) { ClipboardShortcuts.vibrateLikeAKey(pressed); }
    @Override protected SharedPreferences preferences() { return PatchPreferences.get(this); }
    @Override protected java.util.Set<String> switchKeys() {
        return new java.util.HashSet<>(java.util.Arrays.asList(
            PatchPreferences.SUGGESTION_CLIPBOARD, PatchPreferences.EMOJI_HOLD, PatchPreferences.HIDE_AI_EXTRAS,
            PatchPreferences.PASSWORD_TOOLBAR, PatchPreferences.TELEMETRY_OFF, PatchPreferences.HIDE_SYNC_ROW,
            PatchPreferences.SETTINGS_DARK, PatchPreferences.BACK_CLOSES_CLIPBOARD, PatchPreferences.HIDE_STICKERS,
            PatchPreferences.HIDE_CAMERA, PatchPreferences.COMBINED_EMOJI, PatchPreferences.TIDY_UP,
            PatchPreferences.VOICE_PAUSE, PatchPreferences.VOICE_HOLD,
            PatchPreferences.SAVE_WORD, PatchPreferences.UNDO_REDO, PatchPreferences.HIDE_TRANSLATOR,
            PatchPreferences.HIDE_REWARDS, PatchPreferences.HIDE_WRITING_ASSISTANT, PatchPreferences.PRIVATE_TABS));
    }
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
    private static String page(String model) {
        return "https://huggingface.co/" + (model.endsWith("unified") ? "nvidia/parakeet-unified-en-0.6b"
                : model.endsWith("ultra") ? "moondream/parakeet-ultra" : "nvidia/parakeet-tdt-0.6b-v2");
    }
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
        boolean undoRedo = PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_UNDO_REDO);
        String folder = folder();
        if (folder == null) {
            if (voice) folder(VOICE);
            if (saveWord) toggle("Save word", "Hold a suggestion to save or remove the word.", PatchPreferences.SAVE_WORD, false);
            if (undoRedo) toggle("Undo and redo", "Two buttons in the toolbar.", PatchPreferences.UNDO_REDO, true);
            if (PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_GLASS)) glassRow();
            if (clipboard || password) folder(CLIPBOARD);
            if (panel) folder(PANEL);
            if (ai || telemetry) folder(AI);
        } else if (folder.equals(CLIPBOARD)) {
            if (clipboard) {
                toggle("Suggestion bar", "Tap the icon beside the suggestions.", PatchPreferences.SUGGESTION_CLIPBOARD, true);
                toggle("Emoji key", "Hold the emoji key to open the clipboard.", PatchPreferences.EMOJI_HOLD, true);
                toggle("Hide Syncing ON", "Remove the sync row at the top of the clipboard.", PatchPreferences.HIDE_SYNC_ROW, true);
                toggle("Back to keyboard", "Back returns to the main keyboard from emoji, GIF, clipboard, and other panels.", PatchPreferences.BACK_CLOSES_CLIPBOARD, true);
                toggle("Private tabs", "Open the clipboard in private and incognito tabs.", PatchPreferences.PRIVATE_TABS, true);
            }
            if (password) toggle("Password fields", "Show the toolbar and clipboard in password fields.", PatchPreferences.PASSWORD_TOOLBAR, true);
        } else if (folder.equals(VOICE)) {
            if (voice) {
                deleteRow = null;
                boolean tidy = PatchFeatures.installed(this, TIDY_MARKER);
                card(this::voiceRows);
                if (tidy) card(this::tidyRows);
                // With the top switch off none of the rest is in use; only that switch, the first row, stays live.
                if (!Store.on(this)) {
                    grayOut(content.getChildCount() - (tidy ? 2 : 1), 1, deleteRow);
                    if (tidy) grayOut(content.getChildCount() - 1, 0, null);
                }
            }
        } else if (folder.equals(PANEL)) {
            toggle("Combined emoji tab", "Guesses, locked, then recent. Hold any emoji to lock it there.", PatchPreferences.COMBINED_EMOJI, false);
            toggle("Hide stickers", "Remove stickers from the emoji panel and toolbar.", PatchPreferences.HIDE_STICKERS, false);
            toggle("Hide camera", "Remove the camera from the emoji panel.", PatchPreferences.HIDE_CAMERA, false);
        } else {
            if (ai) toggle("Hide AI extras", "Keep predictions and autocorrect.", PatchPreferences.HIDE_AI_EXTRAS, true);
            if (telemetry) toggle("Turn off usage telemetry", "Stop SwiftKey sending usage data.", PatchPreferences.TELEMETRY_OFF, false);
        }
    }

    private void glassRow() {
        int look = preferences().getInt(PatchPreferences.GLASS_KEYS, 0);
        choiceRow("Glass keys", GlassKeys.NAMES[look] + ". Needs key borders on in SwiftKey's theme settings.", () -> {
            AlertDialog box = DialogLook.builder(this, darkMode()).setTitle("Glass keys")
                    .setSingleChoiceItems(GlassKeys.NAMES, look, (dialog, which) -> {
                        preferences().edit().putInt(PatchPreferences.GLASS_KEYS, which).apply();
                        dialog.dismiss();
                        redraw();
                    })
                    .setNegativeButton("Cancel", null).create();
            DialogLook.show(box, darkMode(), false);
        });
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

    /** A bordered box around one section, so it is plain where it ends and the next begins. */
    private void card(Runnable rows) {
        LinearLayout page = content;
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(px(14), px(4), px(14), px(8));
        GradientDrawable box = new GradientDrawable();
        box.setColor(dark ? 0xFF1C1E22 : 0xFFFAFAFC);
        box.setCornerRadius(px(14));
        box.setStroke(px(1), dark ? 0xFF393B42 : 0xFFE1E3E8);
        content.setBackground(box);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        // The space goes between boxes only, so the page ends the same distance below the last one as below any row.
        if (page.getChildCount() > 0) p.topMargin = px(20);
        page.addView(content, p);
        rows.run();
        content = page;
    }

    private int px(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    /** Grays out a box's rows from the given one down, but not the one to keep, and stops them taking taps. */
    private void grayOut(int box, int from, View keep) {
        ViewGroup rows = (ViewGroup) content.getChildAt(box);
        for (int i = from; i < rows.getChildCount(); i++) {
            if (rows.getChildAt(i) == keep) continue;
            rows.getChildAt(i).setAlpha(0.38f);
            disable(rows.getChildAt(i));
        }
    }

    private static void disable(View view) {
        view.setEnabled(false);
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) disable(group.getChildAt(i));
    }

    /** A row that only reports, laid out like the rows that can be tapped. */
    private void statusRow(String title, String subtitle) {
        choiceRow(title, subtitle, () -> { });
        ViewGroup row = (ViewGroup) content.getChildAt(content.getChildCount() - 1);
        row.removeViewAt(1);
        row.setOnClickListener(null);
        row.setClickable(false);
        row.setFocusable(false);
        row.setBackground(null);
    }

    /** A row that removes something, in red. */
    private void removeRow(String title, String subtitle, Runnable open) {
        choiceRow(title, subtitle, open);
        int red = dark ? 0xFFFF7B72 : 0xFFB3261E;
        ViewGroup row = (ViewGroup) content.getChildAt(content.getChildCount() - 1);
        ((TextView) ((ViewGroup) row.getChildAt(0)).getChildAt(0)).setTextColor(red);
        ViewGroup.LayoutParams marker = row.getChildAt(1).getLayoutParams();
        row.removeViewAt(1);
        row.addView(new SettingsChevron(this, red), marker);
    }

    /** The row that deletes the model, when it is on the screen. */
    private View deleteRow;

    private void voiceRows() {
        toggle("Use Better voice typing", "Off uses SwiftKey's own voice typing.", Store.on(this),
                on -> {
                    boolean changed = Store.setOn(this, on);
                    // After the switch has moved, the rows under it gray out or come back.
                    if (changed) content.postDelayed(this::redraw, 250);
                    if (Store.on(this)) VoiceNames.due();
                    else VoiceNames.forget(this);
                    if (changed) return;
                    Toast.makeText(this, "Couldn't change it. Check free storage and try again.", Toast.LENGTH_LONG).show();
                    recreate();
                });
        toggle("New voice bar and punctuation", "", Store.fresh(this),
                on -> {
                    if (Store.setFresh(this, on)) return;
                    Toast.makeText(this, "Couldn't change it. Check free storage and try again.", Toast.LENGTH_LONG).show();
                    recreate();
                });
        if (Build.VERSION.SDK_INT >= 33)
            toggle("Pause button", "On the new voice bar.", PatchPreferences.VOICE_PAUSE, false);
        toggle("Hold to talk", "Hold the new voice bar to speak, let go to stop.", PatchPreferences.VOICE_HOLD, false);
        reading("SwiftKey's built-in voice typing sends your voice to Google. This "
                + "replaces it with a more modern speech-to-text model that runs on your phone, cleans up your text, "
                + "and adds proper punctuation. After a one-time download, it works offline and your voice is not "
                + "sent anywhere.");
        section("VOICE MODEL");
        String model = Store.picked(this);
        String downloading = DownloadService.running();
        boolean downloaded = Store.ready(this, model);
        for (String choice : Store.models()) {
            String about = choice.endsWith("unified") ? "NVIDIA's later English model."
                    : choice.endsWith("ultra") ? "Moondream's further training of NVIDIA's multilingual model."
                    : "Made by NVIDIA. Uses your SwiftKey learned words. English only.";
            boolean used = choice.equals(model);
            choiceRow(Store.title(choice), (used ? (downloaded ? "In use. " : "Picked. Used once downloaded. ") : "") + about + (used ? " Tap to visit its page." : ""),
                    () -> {
                        if (used) open(page(choice));
                        else if (Store.setModel(this, choice)) redraw();
                        else Toast.makeText(this, "Couldn't change it. Check free storage.", Toast.LENGTH_LONG).show();
                    });
        }
        String title = Store.title(model);
        String size = Store.megabytes(model) + " MB.";
        if (downloading != null) {
            statusRow("Downloading " + Store.title(downloading) + " " + DownloadService.percent() + "%",
                    "You can leave this page.");
            content.removeCallbacks(poll);
            content.postDelayed(poll, 2000);
        } else if (!downloaded) {
            choiceRow("Download " + title, "Takes " + size, this::askDownload);
        } else {
            // This one keeps working with voice typing off.
            removeRow("Delete " + title, "Frees up " + size, this::askDelete);
            deleteRow = content.getChildAt(content.getChildCount() - 1);
        }
        if (DownloadService.failed()) note("Download failed", "Check your connection, then tap Download again.");
    }

    private void tidyRows() {
        section("TIDY UP");
        if (TidyUp.hasOriginal()) choiceRow("Copy words from before Tidy up", "Kept for ten minutes.", () -> {
            TidyUp.copyOriginal(this);
            redraw();
        });
        toggle("Tidy up button", "Cleans up what you just dictated.", PatchPreferences.TIDY_UP, true);
        reading("Like Gboard's Rambler: tap Tidy up after voice typing and what you said is rewritten to read "
                + "clearly. Undo brings your words back. Your text is sent to Cloudflare, never your voice.");
        if (Connect.pending(this) != null) {
            choiceRow("Finish connecting", "Choose the Cloudflare account to use.", this::confirmAccount);
            return;
        }
        if (Cloudflare.signedIn(this)) {
            testRow();
            choiceRow("Connected to Cloudflare", "Tap to disconnect.", this::askDisconnect);
            return;
        }
        if (Cloudflare.unreadable(this)) note("Sign in again", "What was saved can't be read any more.");
        boolean pasted = !Cloudflare.key(this).isEmpty() && !Cloudflare.account(this).isEmpty();
        choiceRow("Connect Cloudflare", "Opens your browser. Sign in or sign up, then tap Authorize.", this::connect);
        if (pasted) {
            testRow();
            choiceRow("Remove key and account ID", "Deletes them from this phone.", this::disconnect);
        }
    }

    /** The settings screen now in front; a rotated or rebuilt one takes over. */
    private static WeakReference<PatchSettingsActivity> front = new WeakReference<>(null);

    /** The browser came back from a sign-in; may be called on any thread. */
    public static void signInAnswered(Context app, String problem) {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (problem != null) Toast.makeText(app, problem, Toast.LENGTH_LONG).show();
            PatchSettingsActivity now = front.get();
            if (now == null || now.isFinishing() || now.isDestroyed() || !VOICE.equals(now.folder())) return;
            now.redraw();
            if (problem == null) now.confirmAccount();
        });
    }

    private void connect() {
        Context app = getApplicationContext();
        String page = Connect.start(app, problem -> signInAnswered(app, problem));
        if (page == null) Toast.makeText(this, "Couldn't start. Close other sign-in tabs and try again.",
                Toast.LENGTH_LONG).show();
        else open(page);
    }

    private void confirmAccount() {
        Connect.Pending found = Connect.pending(this);
        if (found == null) return;
        int[] chosen = {0};
        AlertDialog box = DialogLook.builder(this, darkMode()).setTitle("Use this Cloudflare account?")
                .setSingleChoiceItems(found.names, 0, (dialog, which) -> chosen[0] = which)
                .setPositiveButton("Use it", (dialog, which) -> {
                    boolean saved = Connect.confirm(getApplicationContext(), found, chosen[0]);
                    Toast.makeText(this, saved ? "Cloudflare is connected." : "This phone couldn't save it. Try again.",
                            Toast.LENGTH_LONG).show();
                    redraw();
                })
                .setNegativeButton("Cancel", (dialog, which) -> {
                    Connect.cancel(this);
                    redraw();
                })
                // Back, or a tap outside, gives the sign-in up too.
                .setOnCancelListener(dialog -> {
                    Connect.cancel(this);
                    redraw();
                }).create();
        DialogLook.show(box, darkMode(), false);
    }

    private void testRow() {
        choiceRow("Test connection", "Sends a few test words to Cloudflare.", () -> {
            Context app = getApplicationContext();
            Toast.makeText(app, "Testing…", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                String problem = Cloudflare.check(app);
                runOnUiThread(() -> Toast.makeText(app, problem == null ? "It works." : problem,
                        Toast.LENGTH_LONG).show());
            }, "mtndale-tidy-test").start();
        });
    }

    private void askDisconnect() {
        AlertDialog box = DialogLook.builder(this, darkMode()).setTitle("Disconnect Cloudflare?")
                .setPositiveButton("Disconnect", (dialog, which) -> disconnect())
                .setNegativeButton("Cancel", null).create();
        DialogLook.show(box, darkMode(), true);
    }

    private void disconnect() {
        if (!Cloudflare.forget(this)) Toast.makeText(this, "Couldn't remove it.", Toast.LENGTH_LONG).show();
        redraw();
    }

    private void open(String page) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(page)).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (RuntimeException unavailable) {
            Toast.makeText(this, "No app can open this page.", Toast.LENGTH_SHORT).show();
        }
    }

    private void askDelete() {
        AlertDialog box = DialogLook.builder(this, darkMode()).setTitle("Delete " + Store.title(Store.picked(this)) + "?")
                .setPositiveButton("Delete", (dialog, which) -> {
                    if (!Store.delete(this, Store.picked(this))) {
                        Toast.makeText(this, "Couldn't remove it.", Toast.LENGTH_LONG).show();
                    }
                    redraw();
                })
                .setNegativeButton("Cancel", null).create();
        DialogLook.show(box, darkMode(), true);
    }

    /** The download shows its progress in a notification, so Android 13 and later asks for that first. */
    private void askDownload() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, ASK_DOWNLOAD);
        } else download();
    }

    private void download() {
        Intent intent = new Intent(this, DownloadService.class).putExtra("model", Store.picked(this));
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
        front = new WeakReference<>(this);
        if (VOICE.equals(folder())) {
            // Without the Tidy up patch nothing here may sign in or go online.
            if (!PatchFeatures.installed(this, TIDY_MARKER)) {
                redraw();
                return;
            }
            // A sign-in whose listener was closed along with the app starts listening again.
            Context app = getApplicationContext();
            if (Connect.resume(app, problem -> signInAnswered(app, problem))) ConnectService.hold(app);
            redraw();
        }
    }
}
