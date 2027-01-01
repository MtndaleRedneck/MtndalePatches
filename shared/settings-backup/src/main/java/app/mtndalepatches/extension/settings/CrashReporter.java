package app.mtndalepatches.extension.settings;

import android.app.Activity;
import java.util.TreeSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.Map;
import java.util.Locale;
import java.util.List;
import java.util.Date;
import java.text.SimpleDateFormat;
import java.io.IOException;
import android.content.pm.PackageManager;
import android.app.ApplicationExitInfo;
import android.app.ActivityManager;
import android.annotation.TargetApi;
import android.app.AlertDialog;
import android.app.Application;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.Consumer;

/**
 * Keeps the last crash on the phone and offers it the next time a screen of the app opens. The settings screen can
 * also show a report at any time, with or without a crash. Nothing is sent by itself. Exception messages are left out, since they can hold text the user typed. It is a provider only so that Android
 * starts it with the app.
 */
public final class CrashReporter extends ContentProvider {
    private static final String FILE = "mtndale_crash.txt";
    /** A crash that has been offered, kept for the report on the settings screen. */
    private static final String SEEN = "mtndale_crash_last.txt";
    private static final int LIMIT = 4000;
    private static final String MARKERS = "app.mtndalepatches.enabled.";
    private static boolean showing;

    static boolean installed(Context context) {
        return context.getPackageManager().resolveContentProvider(context.getPackageName() + ".mtndale.crash", 0) != null;
    }

    @Override public boolean onCreate() {
        try {
            Context context = getContext().getApplicationContext();
            if (context == null) context = getContext();
            record(context);
            if (context instanceof Application) offer((Application) context);
        } catch (RuntimeException ignored) {
            // The app starts as usual without crash reports.
        }
        return true;
    }

    private static void record(Context context) {
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> {
            try {
                Files.write(new File(context.getFilesDir(), FILE).toPath(),
                        describe(context, failure).getBytes(StandardCharsets.UTF_8));
            } catch (Throwable ignored) {
                // Never stand in the way of the app's own crash handling.
            }
            if (previous != null) previous.uncaughtException(thread, failure);
        });
    }

    private static String appName(Context context) {
        String name = context.getPackageName();
        // A clone keeps the app's name in front of its own ending.
        if (name.startsWith("com.accuweather.android")) return "AccuWeather";
        return "com.github.android".equals(name) ? "GitHub" : "SwiftKey";
    }

    private static String appVersion(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (Exception unavailable) {
            return "unknown";
        }
    }

    private static String describe(Context context, Throwable failure) {
        StringBuilder text = new StringBuilder(header(context));
        text.append("\nCrashed ").append(time(System.currentTimeMillis()));
        for (Throwable cause = failure; cause != null && text.length() < LIMIT; cause = cause.getCause()) {
            text.append(cause == failure ? "\n" : "\nCaused by ").append(cause.getClass().getName());
            for (StackTraceElement frame : cause.getStackTrace()) {
                if (text.length() >= LIMIT) break;
                text.append("\n  at ").append(frame);
            }
        }
        return text.toString();
    }

    private static String header(Context context) {
        return appName(context) + ' ' + appVersion(context)
                + "\nPatch " + ReleaseCheck.VERSION
                + "\nAndroid " + Build.VERSION.RELEASE + ", " + Build.MODEL;
    }

    private static String time(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(millis));
    }

    private static void seen(File file) {
        if (!file.renameTo(new File(file.getParentFile(), SEEN))) file.delete();
    }

    /** The report from the settings screen. It works with or without a crash. */
    static void showReport(Activity activity, SharedPreferences switches, Set<String> keys) {
        String report = fullReport(activity, switches, keys);
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Crash report")
                .setView(details(builder.getContext(), report))
                .setNeutralButton("Close", (d, which) -> buzz(d, which))
                .setNegativeButton("Copy", (d, which) -> {
                    buzz(d, which);
                    copy(activity, report);
                })
                .setPositiveButton("Report on GitHub", (d, which) -> {
                    buzz(d, which);
                    report(activity, report, "");
                })
                .show();
    }

    /**
     * Versions, the phone, the installed features, the patches' own on or off switches, errors the patches carried on past, the last
     * crash, and why Android last closed the app. No text the user typed: only the patches' own switch names and their on or off
     * state are reported from the settings, and no exception messages.
     */
    private static String fullReport(Context context, SharedPreferences switches, Set<String> keys) {
        StringBuilder text = new StringBuilder(header(context));
        text.append("\n\nFeatures:");
        try {
            Bundle data = context.getPackageManager()
                    .getApplicationInfo(context.getPackageName(), PackageManager.GET_META_DATA).metaData;
            if (data != null) {
                for (String key : new TreeSet<>(data.keySet())) {
                    if (key.startsWith(MARKERS)) text.append("\n  ").append(key.substring(MARKERS.length()));
                }
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            Failures.log(unavailable);
        }
        text.append("\n\nSwitches you have set:");
        for (Map.Entry<String, ?> entry : new TreeMap<String, Object>(switches.getAll()).entrySet()) {
            if (keys.contains(entry.getKey()) && entry.getValue() instanceof Boolean) {
                text.append("\n  ").append(entry.getKey()).append((Boolean) entry.getValue() ? ": on" : ": off");
            }
        }
        text.append("\n\nErrors the patches carried on past since the app started:");
        List<String> errors = Failures.recent();
        if (errors.isEmpty()) text.append(" none");
        for (String error : errors) text.append('\n').append(error);
        for (String note : Failures.notes()) text.append("\n\n").append(note);
        text.append("\n\nLast crash:");
        File file = new File(context.getFilesDir(), FILE);
        if (!file.exists()) file = new File(context.getFilesDir(), SEEN);
        if (!file.exists()) {
            text.append(" none recorded");
        } else {
            try {
                text.append('\n').append(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            } catch (IOException unreadable) {
                Failures.log(unreadable);
                text.append(" could not be read");
            }
        }
        if (Build.VERSION.SDK_INT >= 30) exits(context, text);
        return text.toString();
    }

    /** Only the kind of exit and its time: Android's description of an exit is left out. */
    @TargetApi(30)
    private static void exits(Context context, StringBuilder text) {
        text.append("\n\nTimes Android closed the app for a problem:");
        int found = 0;
        try {
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            for (ApplicationExitInfo exit : manager.getHistoricalProcessExitReasons(null, 0, 30)) {
                String why = why(exit.getReason());
                if (why == null) continue;
                text.append("\n  ").append(time(exit.getTimestamp())).append(' ').append(why);
                if (++found == 5) break;
            }
        } catch (RuntimeException unavailable) {
            Failures.log(unavailable);
        }
        if (found == 0) text.append(" none recorded");
    }

    @TargetApi(30)
    private static String why(int reason) {
        switch (reason) {
            case ApplicationExitInfo.REASON_CRASH: return "crash";
            case ApplicationExitInfo.REASON_CRASH_NATIVE: return "native crash";
            case ApplicationExitInfo.REASON_ANR: return "froze";
            case ApplicationExitInfo.REASON_LOW_MEMORY: return "low memory";
            case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: return "used too many resources";
            case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE: return "failed to start";
            default: return null;
        }
    }

    private static void offer(Application application) {
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity activity) { show(activity); }
            @Override public void onActivityCreated(Activity activity, Bundle state) { }
            @Override public void onActivityStarted(Activity activity) { }
            @Override public void onActivityPaused(Activity activity) { }
            @Override public void onActivityStopped(Activity activity) { }
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
            @Override public void onActivityDestroyed(Activity activity) { }
        });
    }

    /** The vibration a touch on the report gives. None unless the app supplies one. */
    public static volatile Consumer<View> touched;

    private static void buzz(DialogInterface dialog, int which) {
        Consumer<View> vibrate = touched;
        if (vibrate != null) vibrate.accept(((AlertDialog) dialog).getButton(which));
    }

    private static void show(Activity activity) {
        File file = new File(activity.getFilesDir(), FILE);
        if (showing || !file.exists()) return;
        try {
            String report = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            AlertDialog.Builder builder = new AlertDialog.Builder(activity);
            AlertDialog dialog = builder
                    .setTitle(appName(activity) + " closed unexpectedly")
                    .setView(details(builder.getContext(), report))
                    .setNeutralButton("Close", (d, which) -> {
                        buzz(d, which);
                        seen(file);
                    })
                    .setNegativeButton("Copy", (d, which) -> {
                        buzz(d, which);
                        copy(activity, report);
                        seen(file);
                    })
                    .setPositiveButton("Report on GitHub", (d, which) -> {
                        buzz(d, which);
                        report(activity, report, " closed unexpectedly");
                        seen(file);
                    })
                    .create();
            dialog.setOnDismissListener(d -> showing = false);
            showing = true;
            dialog.show();
        } catch (Exception failure) {
            showing = false;
        }
    }

    /** The details scroll on their own, in a box short enough that the three buttons stay on screen under it. */
    private static View details(Context context, String report) {
        float density = context.getResources().getDisplayMetrics().density;
        int limit = Math.round(context.getResources().getDisplayMetrics().heightPixels * 0.35f);
        TextView text = new TextView(context);
        text.setText(report);
        text.setTextIsSelectable(true);
        int side = Math.round(24 * density);
        text.setPadding(side, Math.round(8 * density), side, Math.round(8 * density));
        ScrollView scroll = new ScrollView(context) {
            @Override protected void onMeasure(int width, int height) {
                int room = MeasureSpec.getMode(height) == MeasureSpec.UNSPECIFIED ? limit
                        : Math.min(limit, MeasureSpec.getSize(height));
                super.onMeasure(width, MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST));
            }
        };
        scroll.addView(text);
        return scroll;
    }

    private static void copy(Activity activity, String report) {
        ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("Crash details", report));
    }

    private static void report(Activity activity, String report, String what) {
        Uri url = Uri.parse(ReleaseCheck.ISSUES_URL + "/new").buildUpon()
                .appendQueryParameter("template", "bug_report.yml")
                .appendQueryParameter("title", "Bug: " + appName(activity) + what)
                .appendQueryParameter("app", appName(activity))
                .appendQueryParameter("app-version", appVersion(activity))
                .appendQueryParameter("patch-version", ReleaseCheck.VERSION)
                .build();
        // The details travel by clipboard, so nothing from the crash is in the web address.
        copy(activity, report);
        Toast.makeText(activity, "Details copied. Paste them into the report.", Toast.LENGTH_LONG).show();
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(activity, "No app can open GitHub. The details were copied.", Toast.LENGTH_LONG).show();
        }
    }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
