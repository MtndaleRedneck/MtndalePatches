package app.mtndalepatches.extension.settings;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import java.io.IOException;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public abstract class SettingsBackupActivity extends Activity {
    private static final int EXPORT = BackupPickerState.EXPORT;
    private static final int IMPORT = BackupPickerState.IMPORT;
    private static final ExecutorService FILES = boundedWorkers("Mtndale-backup-provider");
    private static final ExecutorService CANCEL = boundedWorkers("Mtndale-backup-cancel");
    private static final ExecutorService RESTORES = Executors.newSingleThreadExecutor(r -> new Thread(r, "Mtndale-backup-restore"));

    private static ExecutorService boundedWorkers(String name) {
        return new ThreadPoolExecutor(0, 2, 30, TimeUnit.SECONDS, new SynchronousQueue<>(),
            r -> new Thread(r, name));
    }

    private static final class FileJob {
        final int operation;
        final CancellationSignal signal = new CancellationSignal();
        volatile boolean abandoned;
        FileJob(int operation) { this.operation = operation; }
        void cancel() {
            abandoned = true;
            // Cancellation can call into a document provider. Never do that from the UI thread.
            try { CANCEL.execute(signal::cancel); }
            catch (RejectedExecutionException unavailable) {
                Failures.log(unavailable);
                /* Abandoned work still drops its result. */
            }
        }
    }
    private BackupOptions options;
    private View exportRow, importRow;
    private TextView status;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private Work work;
    private final Runnable listener = this::refresh;
    private AlertDialog restoreDialog;
    private Runnable unregisterSystemBack;
    private static final class Work {
        boolean busy, restoring, changed;
        final BackupPickerState picker = new BackupPickerState();
        FileJob file;
        String message = "";
        Map<String, Boolean> preview;
        Map<String, Boolean> exportSnapshot;
        Runnable observer;
        void refresh() { if (observer != null) observer.run(); }
        void finish(String message) {
            this.message = message;
            busy = false;
            restoring = false;
            refresh();
        }
    }
    private int surface, ink, secondary, line;

    protected abstract String targetApp();
    protected abstract BackupOptions loadOptions();
    protected abstract String optionLabel(String key);
    protected String successMessage() { return "Settings restored."; }
    protected boolean darkMode() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override protected void onCreate(Bundle saved) {
        boolean dark = darkMode();
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(saved);
        options = loadOptions();
        Object previous = getLastNonConfigurationInstance();
        work = previous instanceof Work ? (Work) previous : new Work();
        if (!(previous instanceof Work) && saved != null) {
            work.changed = saved.getBoolean("backup_settings_changed");
            work.message = saved.getBoolean("backup_settings_working")
                ? "The file operation was interrupted. Check the file or settings before retrying."
                : saved.getString("backup_settings_message", "");
            work.picker.restore(saved.getInt("backup_settings_picker"), saved.getInt("backup_settings_request"));
            work.preview = readState(saved.getBundle("backup_settings_preview"));
            work.exportSnapshot = readState(saved.getBundle("backup_settings_export"));
        }
        surface = dark ? 0xFF121212 : Color.WHITE;
        ink = dark ? 0xFFF1F1F1 : 0xFF171717;
        secondary = dark ? 0xFFB9B9B9 : 0xFF5B5B5B;
        line = dark ? 0xFF393B42 : 0xFFE1E3E8;
        getWindow().setStatusBarColor(surface);
        getWindow().setNavigationBarColor(surface);
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        SystemBarInsets.matchIconContrast(getWindow(), dark);
        render();
    }

    @Override public Object onRetainNonConfigurationInstance() { return work; }

    @Override protected void onStart() {
        super.onStart();
        work.observer = listener;
        refresh();
    }

    @Override protected void onStop() {
        stopSystemBackOverride();
        if (work.observer == listener) work.observer = null;
        super.onStop();
    }

    @Override protected void onDestroy() {
        stopSystemBackOverride();
        if (isFinishing()) abandonProvider();
        if (restoreDialog != null) restoreDialog.dismiss();
        super.onDestroy();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // A recreated activity may never get a result from the former picker. Once this
        // screen is interactive again, prefer a fresh picker over a permanently disabled screen.
        if (hasFocus && work != null && work.picker.clearRecoveredOnFocus()) {
            work.exportSnapshot = null;
            work.finish("The file operation was interrupted. Check the file or settings before retrying.");
        }
    }

    // For Android before 13. From 13 on, updateSystemBackOverride() takes Back over while work is running.
    @SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() { handleBack(); }

    private void handleBack() {
        if (work.restoring) return;
        FileJob job = abandonProvider();
        if (job != null) {
            Toast.makeText(getApplicationContext(), job.operation == EXPORT
                ? "Export wasn't confirmed. Check the selected file."
                : "Import canceled. No settings were changed.", Toast.LENGTH_SHORT).show();
        }
        finishAfterTransition();
    }

    private void updateSystemBackOverride() {
        // Leave Android's normal Back animation/default handling alone outside active operations.
        if (!work.busy) {
            stopSystemBackOverride();
        } else if (Build.VERSION.SDK_INT >= 33 && unregisterSystemBack == null) {
            unregisterSystemBack = Api33.bind(this, this::handleBack);
        }
    }

    private void stopSystemBackOverride() {
        if (unregisterSystemBack == null) return;
        unregisterSystemBack.run();
        unregisterSystemBack = null;
    }

    @TargetApi(33)
    private static final class Api33 {
        static Runnable bind(Activity activity, Runnable back) {
            OnBackInvokedDispatcher dispatcher = activity.getOnBackInvokedDispatcher();
            OnBackInvokedCallback callback = back::run;
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            return () -> dispatcher.unregisterOnBackInvokedCallback(callback);
        }
    }

    private FileJob abandonProvider() {
        FileJob job = work == null ? null : work.file;
        if (job != null) {
            work.file = null;
            work.busy = false;
            job.cancel();
        }
        return job;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("backup_settings_changed", work.changed);
        state.putBoolean("backup_settings_working", work.busy);
        state.putString("backup_settings_message", work.message);
        state.putInt("backup_settings_picker", work.picker.operation());
        state.putInt("backup_settings_request", work.picker.requestCode());
        state.putBundle("backup_settings_preview", saveState(work.preview));
        state.putBundle("backup_settings_export", saveState(work.exportSnapshot));
        super.onSaveInstanceState(state);
    }

    private static Bundle saveState(Map<String, Boolean> values) {
        if (values == null) return null;
        Bundle state = new Bundle();
        for (Map.Entry<String, Boolean> entry : values.entrySet()) state.putBoolean(entry.getKey(), entry.getValue());
        return state;
    }
    private Map<String, Boolean> readState(Bundle state) {
        if (state == null || state.isEmpty() || !options.keys().containsAll(state.keySet())) return null;
        Map<String, Boolean> values = new LinkedHashMap<>();
        for (String key : state.keySet()) values.put(key, state.getBoolean(key));
        return values;
    }

    /** The vibration a touch on this screen gives. None unless the app's screen supplies one. */
    protected void buzz(View pressed) {}

    private void render() {
        LinearLayout full = column();
        full.setBackgroundColor(surface);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("‹", 28, ink, false);
        back.setMinHeight(dp(54));
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Back");
        back.setOnClickListener(v -> { buzz(v); handleBack(); });
        back.setFocusable(true);
        bar.addView(back, new LinearLayout.LayoutParams(dp(52), -2));
        TextView title = text("Import / export settings", 20, ink, true);
        title.setPadding(0, dp(6), dp(12), dp(6));
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        full.addView(bar);
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = column();
        body.setPadding(dp(16), dp(18), dp(16), dp(20));
        scroll.addView(body);
        full.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(full);
        SystemBarInsets.apply(full);
        exportRow = row(body, "Export settings", v -> picker(EXPORT));
        importRow = row(body, "Import settings", v -> picker(IMPORT));
        status = text("", 14, ink, false);
        status.setPadding(0, dp(8), 0, 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
    }

    private void refresh() {
        if (isFinishing() || isDestroyed()) return;
        updateSystemBackOverride();
        if (work.changed) setResult(RESULT_OK);
        boolean hasOptions = !options.keys().isEmpty();
        boolean actions = hasOptions && !work.busy && !work.picker.pending();
        exportRow.setEnabled(actions);
        importRow.setEnabled(actions);
        exportRow.setAlpha(hasOptions ? 1f : 0.55f);
        importRow.setAlpha(hasOptions ? 1f : 0.55f);
        status.setText(!hasOptions ? "No patch settings are available in this installation." : work.message);
        if (work.preview != null && !work.busy && restoreDialog == null) showConfirmation();
    }

    private void picker(int operation) {
        if (work.busy || work.picker.pending() || options.keys().isEmpty()) return;
        if (operation == EXPORT) {
            Map<String, Boolean> snapshot = options.snapshot();
            if (snapshot.isEmpty()) {
                work.finish("There are no patch settings to export.");
                return;
            }
            work.exportSnapshot = snapshot;
        }
        Intent intent = new Intent(operation == EXPORT ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(operation == EXPORT ? "application/json" : "*/*");
        if (operation == EXPORT) intent.putExtra(Intent.EXTRA_TITLE, "Mtndale-" + targetApp() + "-settings.json");
        int requestCode = work.picker.begin(operation);
        if (requestCode == 0) {
            work.exportSnapshot = null;
            work.finish("The Android file picker is unavailable.");
            return;
        }
        try {
            work.refresh();
            startActivityForResult(intent, requestCode);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Failures.log(unavailable);
            work.picker.clear();
            work.exportSnapshot = null;
            work.finish("The Android file picker is unavailable.");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (isFinishing() || isDestroyed()) return;
        int operation = work.picker.accept(request);
        if (operation == 0) return;
        Map<String, Boolean> snapshot = work.exportSnapshot;
        work.exportSnapshot = null;
        Uri picked = data == null ? null : data.getData();
        if (result != RESULT_OK || picked == null) { work.refresh(); return; }
        if (work.busy || options.keys().isEmpty()) return;
        if (operation == EXPORT && (snapshot == null || snapshot.isEmpty())) {
            work.finish("No export was saved. Try again.");
            return;
        }
        Work pending = work;
        FileJob job = new FileJob(operation);
        BackupOptions allowlist = options;
        ContentResolver resolver = getApplicationContext().getContentResolver();
        String app = targetApp();
        pending.file = job;
        pending.busy = true;
        pending.message = "Working…";
        pending.refresh();
        try {
            FILES.execute(() -> {
                if (job.abandoned) return;
                try {
                    if (job.operation == EXPORT) {
                        BackupStorage.write(resolver, picked, app, snapshot, job.signal, () -> job.abandoned);
                        finishFile(pending, job, "Settings exported.");
                    } else {
                        Map<String, Boolean> decoded = BackupStorage.read(resolver, picked, app, allowlist.accepted(), job.signal, () -> job.abandoned);
                        MAIN.post(() -> {
                            if (!acceptFileResult(pending, job)) return;
                            Map<String, Boolean> changes = allowlist.delta(decoded);
                            pending.preview = changes.isEmpty() ? null : changes;
                            pending.finish(changes.isEmpty() ? "The selected settings already match this app." : "");
                        });
                    }
                } catch (IOException | RuntimeException failure) {
                    Failures.log(failure);
                    finishFile(pending, job, job.operation == EXPORT ? "Couldn't save the settings file."
                        : "Couldn't read supported " + app + " patch settings from that file. Nothing was changed.");
                }
            });
        } catch (RejectedExecutionException busyProvider) {
            Failures.log(busyProvider);
            if (acceptFileResult(pending, job)) pending.finish("The file picker is busy. Try again.");
        }
    }

    private static boolean acceptFileResult(Work pending, FileJob job) {
        if (job.abandoned || pending.file != job) return false;
        pending.file = null;
        return true;
    }

    private static void finishFile(Work pending, FileJob job, String message) {
        MAIN.post(() -> { if (acceptFileResult(pending, job)) pending.finish(message); });
    }

    private void showConfirmation() {
        final Map<String, Boolean> changes = work.preview;
        StringBuilder preview = new StringBuilder();
        for (Map.Entry<String, Boolean> entry : changes.entrySet()) {
            if (preview.length() > 0) preview.append('\n');
            preview.append(optionLabel(entry.getKey())).append(": ").append(entry.getValue() ? "On" : "Off");
        }
        restoreDialog = DialogLook.builder(this, darkMode()).setTitle("Restore patch settings?").setMessage(preview)
            .setNegativeButton("Cancel", (dialog, which) -> {
                buzz(((AlertDialog) dialog).getButton(which));
                work.preview = null;
            })
            .setPositiveButton("Restore", (dialog, which) -> {
                buzz(((AlertDialog) dialog).getButton(which));
                commit(changes);
            }).create();
        restoreDialog.setOnCancelListener(ignored -> work.preview = null);
        restoreDialog.setOnDismissListener(ignored -> restoreDialog = null);
        DialogLook.show(restoreDialog, darkMode(), false);
    }

    private void commit(Map<String, Boolean> changes) {
        Work pending = work;
        BackupOptions allowlist = options;
        String success = successMessage();
        pending.preview = null;
        pending.busy = true;
        pending.restoring = true;
        pending.message = "Working…";
        pending.refresh();
        RESTORES.execute(() -> {
            boolean successFlag;
            try { successFlag = allowlist.apply(changes); }
            catch (RuntimeException failure) {
                Failures.log(failure);
                successFlag = false;
            }
            if (!successFlag) { complete(pending, "Couldn't confirm the settings were saved. Reopen settings to check."); return; }
            MAIN.post(() -> { pending.changed = true; pending.finish(success); });
        });
    }

    private static void complete(Work pending, String message) { MAIN.post(() -> pending.finish(message)); }

    private View row(LinearLayout body, String title, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(67));
        GradientDrawable card = new GradientDrawable();
        card.setColor(surface);
        card.setCornerRadius(dp(14));
        card.setStroke(dp(1), line);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x252B83D2), card, null));
        row.setPadding(dp(16), dp(10), dp(16), dp(10));
        LinearLayout labels = column();
        labels.addView(text(title, 16, ink, true));
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams marker = new LinearLayout.LayoutParams(dp(26), dp(26));
        marker.setMarginStart(dp(8));
        row.addView(new SettingsChevron(this, ink), marker);
        row.setContentDescription(title);
        row.setOnClickListener(v -> { buzz(v); listener.onClick(v); });
        row.setFocusable(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        body.addView(row, params);
        return row;
    }
    private LinearLayout column() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }
    private TextView text(String value, int sp, int color, boolean bold) {
        TextView field = new TextView(this);
        field.setText(value);
        field.setTextSize(sp);
        field.setTextColor(color);
        if (bold) field.setTypeface(Typeface.DEFAULT_BOLD);
        return field;
    }
    private int dp(int value) { return Math.round(getResources().getDisplayMetrics().density * value); }
}
