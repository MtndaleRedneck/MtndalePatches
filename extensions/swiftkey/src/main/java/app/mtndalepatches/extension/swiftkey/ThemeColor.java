package app.mtndalepatches.extension.swiftkey;

import android.content.Context;
import app.mtndalepatches.extension.settings.Failures;
import android.content.SharedPreferences;
import android.view.View;
import java.util.WeakHashMap;

/**
 * The colour SwiftKey's theme gives the icons on the suggestion bar. Kept apart from the clipboard shortcuts so the
 * emoji lock has it when those are left out.
 */
public final class ThemeColor {
    private static final String SAVED = "theme_color";
    private static final WeakHashMap<View, Boolean> BARS = new WeakHashMap<>();

    /** The patch makes Calls, below, read it from the bar directly. */
    public interface Bar {
        int mtndaleThemeColor(View bar);
    }

    public static final class Calls {}

    /** A suggestion bar was laid out. SwiftKey lays the same bar out again, so each one is taken once. */
    public static void barBuilt(View bar) {
        if (BARS.put(bar, Boolean.TRUE) != null) return;
        // Saved for later, once the bar has taken the theme.
        bar.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {
                view.postDelayed(ThemeColor::live, 500);
            }
            @Override public void onViewDetachedFromWindow(View view) {}
        });
        if (bar.isAttachedToWindow()) bar.postDelayed(ThemeColor::live, 500);
    }

    /** The colour from a bar that is still around, or null. */
    static Integer live() {
        for (View bar : BARS.keySet().toArray(new View[0])) {
            try {
                return read(bar);
            } catch (RuntimeException | LinkageError ignored) {
                Failures.log(ignored);
                // Try another bar.
            }
        }
        return null;
    }

    /** The keyboard theme's color: from a live bar, or the last one seen. */
    static Integer saved(Context context) {
        Integer live = live();
        if (live != null) return live;
        SharedPreferences saved = PatchPreferences.get(context);
        return saved.contains(SAVED) ? saved.getInt(SAVED, 0) : null;
    }

    static int read(View bar) {
        int color = ((Bar) (Object) new Calls()).mtndaleThemeColor(bar);
        SharedPreferences saved = PatchPreferences.get(bar.getContext());
        if (saved.getInt(SAVED, 0) != color) saved.edit().putInt(SAVED, color).apply();
        return color;
    }
}
