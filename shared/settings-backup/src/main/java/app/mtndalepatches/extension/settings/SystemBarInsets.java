package app.mtndalepatches.extension.settings;

import android.graphics.Insets;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

/** Keeps a patch-owned full screen clear of the status bar, navigation bar and display cutout. */
public final class SystemBarInsets {
    private SystemBarInsets() {}

    /**
     * Picks dark or light system bar icons to match the screen. Sets the appearance explicitly on
     * API 30+, where clearing only the legacy system UI flags left dark icons on a dark screen (cause
     * not confirmed). Call after the decor view exists.
     */
    public static void matchIconContrast(Window window, boolean dark) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;
        WindowInsetsController controller = window.getInsetsController();
        if (controller == null) return;
        int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        controller.setSystemBarsAppearance(dark ? 0 : mask, mask);
    }

    /** The root's background still extends behind the bars; only its content moves in. */
    public static void apply(View root) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;
        int left = root.getPaddingLeft(), top = root.getPaddingTop();
        int right = root.getPaddingRight(), bottom = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(left + safe.left, top + safe.top, right + safe.right, bottom + safe.bottom);
            return insets;
        });
        root.requestApplyInsets();
    }
}
