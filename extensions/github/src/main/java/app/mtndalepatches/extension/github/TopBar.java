package app.mtndalepatches.extension.github;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.mtndalepatches.extension.settings.SystemBarInsets;

/** The top bar of the patch settings pages: a back chevron and a bold title. */
public final class TopBar {
    private TopBar() {}

    /** The bar with a title. */
    public static LinearLayout titled(Context context, String title, int ink, Runnable back) {
        TextView text = new TextView(context);
        text.setText(title);
        text.setTextSize(20);
        text.setTextColor(ink);
        text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        text.setSingleLine(true);
        text.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        text.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout bar = empty(context, ink, back);
        bar.addView(text, new LinearLayout.LayoutParams(0, dp(context, 54), 1));
        return bar;
    }

    /** The bar with only the back chevron, for a page that puts something else beside it. */
    public static LinearLayout empty(Context context, int ink, Runnable back) {
        LinearLayout bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView chevron = new TextView(context);
        chevron.setText("\u2039");
        chevron.setTextSize(28);
        chevron.setTextColor(ink);
        chevron.setGravity(Gravity.CENTER);
        chevron.setContentDescription("Back");
        chevron.setFocusable(true);
        chevron.setOnClickListener(view -> {
            // A dialog's window is not the one the tap vibration watches.
            if (LocalOptions.haptics()) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            back.run();
        });
        bar.addView(chevron, new LinearLayout.LayoutParams(dp(context, 52), dp(context, 54)));
        return bar;
    }

    /** Gives a full screen dialog the page's color behind both system bars, with icons that read on it. */
    public static void systemBars(Window window, View root, int surface) {
        if (window == null) return;
        boolean dark = Color.luminance(surface) < 0.5f;
        window.setBackgroundDrawable(new ColorDrawable(surface));
        window.setStatusBarColor(surface);
        window.setNavigationBarColor(surface);
        if (Build.VERSION.SDK_INT >= 29) window.setNavigationBarContrastEnforced(false);
        window.getDecorView().setSystemUiVisibility(dark ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        SystemBarInsets.matchIconContrast(window, dark);
        SystemBarInsets.apply(root);
    }

    private static int dp(Context context, int value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }
}
