package app.mtndalepatches.extension.settings;

import android.app.Activity;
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
 * Keeps the last crash on the phone and offers it the next time a screen of the app opens. Nothing is sent by itself.
 * Exception messages are left out, since they can hold text the user typed. It is a provider only so that Android
 * starts it with the app.
 */
public final class CrashReporter extends ContentProvider {
    private static final String FILE = "mtndale_crash.txt";
    private static final int LIMIT = 4000;
    private static boolean showing;

    private static SharedPreferences switches(Context context) {
        return context.getSharedPreferences("mtndale_crash", Context.MODE_PRIVATE);
    }

    static boolean installed(Context context) {
        return context.getPackageManager().resolveContentProvider(context.getPackageName() + ".mtndale.crash", 0) != null;
    }

    static boolean enabled(Context context) { return switches(context).getBoolean("enabled", true); }

    static void setEnabled(Context context, boolean on) {
        switches(context).edit().putBoolean("enabled", on).apply();
        if (!on) new File(context.getFilesDir(), FILE).delete();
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
                if (enabled(context)) Files.write(new File(context.getFilesDir(), FILE).toPath(),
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
        StringBuilder text = new StringBuilder();
        text.append(appName(context)).append(' ').append(appVersion(context))
                .append("\nPatch ").append(ReleaseCheck.VERSION)
                .append("\nAndroid ").append(Build.VERSION.RELEASE).append(", ").append(Build.MODEL);
        for (Throwable cause = failure; cause != null && text.length() < LIMIT; cause = cause.getCause()) {
            text.append(cause == failure ? "\n" : "\nCaused by ").append(cause.getClass().getName());
            for (StackTraceElement frame : cause.getStackTrace()) {
                if (text.length() >= LIMIT) break;
                text.append("\n  at ").append(frame);
            }
        }
        return text.toString();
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
        if (!enabled(activity)) return;
        try {
            String report = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            AlertDialog.Builder builder = new AlertDialog.Builder(activity);
            AlertDialog dialog = builder
                    .setTitle(appName(activity) + " closed unexpectedly")
                    .setView(details(builder.getContext(), report))
                    .setNeutralButton("Close", (d, which) -> {
                        buzz(d, which);
                        file.delete();
                    })
                    .setNegativeButton("Copy", (d, which) -> {
                        buzz(d, which);
                        copy(activity, report);
                        file.delete();
                    })
                    .setPositiveButton("Report on GitHub", (d, which) -> {
                        buzz(d, which);
                        report(activity, report);
                        file.delete();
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

    private static void report(Activity activity, String report) {
        Uri url = Uri.parse(ReleaseCheck.ISSUES_URL + "/new").buildUpon()
                .appendQueryParameter("template", "bug_report.yml")
                .appendQueryParameter("title", "Bug: " + appName(activity) + " closed unexpectedly")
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
