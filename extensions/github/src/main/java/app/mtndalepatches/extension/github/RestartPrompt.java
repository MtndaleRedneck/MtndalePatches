package app.mtndalepatches.extension.github;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import app.fakh.extension.shared.AppRuntime;

/**
 * For a change that applies on the next start: a note at the bottom when it is made, and one question about restarting
 * once the user is out of settings and back in the app, as piko asks on leaving its settings.
 */
public final class RestartPrompt {
    private static final String NOTE = "mtndale_restart_note";
    /** Each changed setting's value before the first change, so that changing it back asks nothing. */
    private static final Map<String, Object> before = new HashMap<>();
    private static final Map<String, Object> pending = new HashMap<>();
    private static boolean watching;

    private RestartPrompt() {}

    public static void changed(Activity activity, String key, Object oldValue, Object newValue) {
        if (!before.containsKey(key)) before.put(key, oldValue);
        if (Objects.equals(before.get(key), newValue)) pending.remove(key);
        else pending.put(key, newValue);
        watch(activity.getApplication());
        if (!pending.isEmpty()) note(activity);
    }

    /** For a change whose old value is not known. */
    public static void changed(Activity activity) {
        changed(activity, "other", null, Boolean.TRUE);
    }

    private static void note(Activity activity) {
        ViewGroup root = activity.findViewById(android.R.id.content);
        if (root == null) return;
        // Posted: a screen that redraws on return would otherwise wipe the note.
        root.post(() -> {
            if (root.findViewWithTag(NOTE) != null) return;
            float density = activity.getResources().getDisplayMetrics().density;
            TextView note = new TextView(activity);
            note.setTag(NOTE);
            note.setText("Takes effect after you restart GitHub.");
            note.setTextSize(14);
            note.setTextColor(0xFFF1F1F1);
            int pad = Math.round(16 * density);
            note.setPadding(pad, pad, pad, pad);
            GradientDrawable card = new GradientDrawable();
            card.setColor(0xFF2B2F36);
            card.setCornerRadius(10 * density);
            note.setBackground(card);
            FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
            int margin = Math.round(12 * density);
            place.setMargins(margin, margin, margin, margin * 4);
            root.addView(note, place);
            root.postDelayed(() -> root.removeView(note), 3000);
        });
    }

    private static void watch(Application application) {
        if (watching) return;
        watching = true;
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity activity) {
                // Every settings screen, the app's own and ours, has Settings in its class name.
                if (pending.isEmpty() || activity.getClass().getName().contains("Settings")) return;
                before.clear();
                pending.clear();
                ask(activity);
            }
            @Override public void onActivityCreated(Activity activity, Bundle state) {}
            @Override public void onActivityStarted(Activity activity) {}
            @Override public void onActivityPaused(Activity activity) {}
            @Override public void onActivityStopped(Activity activity) {}
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
            @Override public void onActivityDestroyed(Activity activity) {}
        });
    }

    private static void ask(Activity activity) {
        boolean dark = LocalOptions.darkMode(activity);
        AlertDialog dialog = new AlertDialog.Builder(activity, dark ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("Restart GitHub?")
                .setMessage("This change applies after GitHub restarts.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Restart", (d, which) -> AppRuntime.restart(activity))
                .create();
        dialog.show();
        float density = activity.getResources().getDisplayMetrics().density;
        GradientDrawable card = new GradientDrawable();
        card.setColor(dark ? 0xFF1E2025 : 0xFFFFFFFF);
        card.setCornerRadius(28 * density);
        dialog.getWindow().setBackgroundDrawable(new InsetDrawable(card, Math.round(24 * density)));
        int blue = dark ? 0xFF58A6FF : 0xFF0969DA;
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(blue);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(blue);
    }
}
