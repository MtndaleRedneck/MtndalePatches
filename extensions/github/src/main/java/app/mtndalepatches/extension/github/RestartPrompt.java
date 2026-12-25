package app.mtndalepatches.extension.github;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;

import app.fakh.extension.shared.AppRuntime;

/** Asks to restart GitHub after a change that applies on the next start, as piko and RVX do. */
public final class RestartPrompt {
    private static AlertDialog open;

    private RestartPrompt() {}

    public static void show(Activity activity) {
        if (activity.isFinishing() || open != null && open.isShowing() && open.getOwnerActivity() == activity) return;
        boolean dark = LocalOptions.darkMode(activity);
        AlertDialog dialog = new AlertDialog.Builder(activity, dark ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("Restart GitHub?")
                .setMessage("This change applies after GitHub restarts.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Restart", (d, which) -> AppRuntime.restart(activity))
                .create();
        dialog.setOwnerActivity(activity);
        dialog.show();
        float density = activity.getResources().getDisplayMetrics().density;
        GradientDrawable card = new GradientDrawable();
        card.setColor(dark ? 0xFF1E2025 : 0xFFFFFFFF);
        card.setCornerRadius(28 * density);
        dialog.getWindow().setBackgroundDrawable(new InsetDrawable(card, Math.round(24 * density)));
        int blue = dark ? 0xFF58A6FF : 0xFF0969DA;
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(blue);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(blue);
        open = dialog;
    }
}
