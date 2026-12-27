package app.mtndalepatches.extension.settings;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.Switch;

/** Puts an app theme's color on a settings screen, kept readable on the screen's light or dark background. */
public final class ThemeColors {
    private ThemeColors() {}

    /** The color, moved toward white or black until text in it can be read on the surface. */
    public static int readable(int color, int surface) {
        int toward = Color.luminance(surface) < 0.5f ? Color.WHITE : Color.BLACK;
        int result = color | 0xFF000000;
        for (int step = 1; step <= 10 && contrast(result, surface) < 4.5f; step++) {
            result = mix(color | 0xFF000000, toward, step / 10f);
        }
        return result;
    }

    public static int mix(int from, int to, float share) {
        return Color.rgb(Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * share),
                Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * share),
                Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * share));
    }

    private static float contrast(int one, int other) {
        float a = Color.luminance(one) + 0.05f, b = Color.luminance(other) + 0.05f;
        return a > b ? a / b : b / a;
    }

    /** Every switch and check box under the view takes the color. */
    public static void tint(View view, int accent, boolean dark) {
        if (view instanceof Switch) {
            Switch toggle = (Switch) view;
            toggle.setThumbTintList(checked(accent, dark ? 0xFFBBBBBB : 0xFFFAFAFA));
            toggle.setTrackTintList(checked(accent & 0x80FFFFFF, dark ? 0xFF3D3D3D : 0xFF9E9E9E));
        } else if (view instanceof CompoundButton) {
            ((CompoundButton) view).setButtonTintList(checked(accent, 0xFF8B8F98));
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) tint(group.getChildAt(i), accent, dark);
        }
    }

    private static ColorStateList checked(int on, int off) {
        return new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{on, off});
    }
}
