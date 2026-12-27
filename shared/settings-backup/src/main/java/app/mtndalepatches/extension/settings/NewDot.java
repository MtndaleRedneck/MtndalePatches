package app.mtndalepatches.extension.settings;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.TextView;

/**
 * The dot beside a setting that has not been seen yet, and beside every folder that holds one. A setting counts as
 * seen once its row has been on screen. There is no time limit.
 *
 * <p>A setting is named by its path, for example {@code "Home Tab/Home page layout"}. Paths added in later releases
 * are appended to the app's list and earlier ones stay, so an unseen setting keeps its dot.
 */
final class NewDot {
    private static final String STORE = "mtndale_new_settings";
    private static final String STARTED = "started";

    private NewDot() {}

    /** On a brand-new install nothing is new, so everything listed now starts as seen. */
    static void start(Context context, String[] paths) {
        SharedPreferences store = store(context);
        if (store.getBoolean(STARTED, false)) return;
        SharedPreferences.Editor editor = store.edit().putBoolean(STARTED, true);
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            if (info.firstInstallTime == info.lastUpdateTime) {
                for (String path : paths) editor.putBoolean(path, true);
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            Failures.log(ignored);
            // Without the install times the settings stay marked as new.
        }
        editor.apply();
    }

    /** Adds the dot after the label of a setting row or a folder row, when there is something unseen there. */
    static void mark(TextView label, String title, boolean folder, String[] paths) {
        SharedPreferences store = store(label.getContext());
        String own = null;
        boolean inside = false;
        for (String path : paths) {
            if (store.getBoolean(path, false)) continue;
            String[] parts = path.split("/");
            if (!folder && parts[parts.length - 1].equals(title)) own = path;
            if (folder) {
                for (int i = 0; i < parts.length - 1; i++) inside |= parts[i].equals(title);
            }
        }
        if (own == null && !inside) return;

        float density = label.getResources().getDisplayMetrics().density;
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xFF1DA1F2);
        int size = Math.round(10 * density);
        dot.setBounds(Math.round(10 * density), 0, Math.round(10 * density) + size, size);
        SpannableStringBuilder text = new SpannableStringBuilder(title).append(' ');
        text.setSpan(new ImageSpan(dot, ImageSpan.ALIGN_BASELINE), title.length(), title.length() + 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        label.setText(text);
        if (own == null) return;

        String seen = own;
        label.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (!label.isShown() || label.getWindowVisibility() != View.VISIBLE
                        || !label.getGlobalVisibleRect(new Rect())) return true;
                label.getViewTreeObserver().removeOnPreDrawListener(this);
                store.edit().putBoolean(seen, true).apply();
                ValueAnimator fade = ValueAnimator.ofInt(255, 0);
                fade.setStartDelay(1000);
                fade.setDuration(600);
                fade.addUpdateListener(animation -> {
                    int alpha = (int) animation.getAnimatedValue();
                    dot.setAlpha(alpha);
                    if (alpha == 0) label.setText(title);
                    else label.invalidate();
                });
                fade.start();
                return true;
            }
        });
    }

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }
}
