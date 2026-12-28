package app.mtndalepatches.extension.swiftkey;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.View;

/** What Tidy up borrows from the rest of the keyboard: its switch, its key feedback and the theme's colors. */
public final class TidyLook {
    public final int surface, ink, accent;

    private TidyLook(int surface, int ink, int accent) {
        this.surface = surface;
        this.ink = ink;
        this.accent = accent;
    }

    public static boolean on(Context context) {
        return PatchPreferences.enabled(context, PatchPreferences.TIDY_UP);
    }

    public static void buzz(View pressed) {
        ClipboardShortcuts.vibrateLikeAKey(pressed);
    }

    /** Colors of the running theme: the bar's own background and its button color. */
    public static TidyLook of(Context context, View bar) {
        boolean night = (context.getResources().getConfiguration().uiMode & 0x30) == 0x20;
        int surface = night ? 0xff2b2b2f : 0xfff1f2f4;
        for (View at = bar; at != null; at = at.getParent() instanceof View ? (View) at.getParent() : null) {
            Drawable background = at.getBackground();
            if (background == null || at.getWidth() < 2 || at.getHeight() < 2) continue;
            Bitmap pixel = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(pixel);
            canvas.translate(-2, -at.getHeight() / 2f);
            background.draw(canvas);
            int color = pixel.getPixel(0, 0);
            pixel.recycle();
            if (Color.alpha(color) > 0x80) {
                surface = color | 0xff000000;
                break;
            }
        }
        Integer themed = ClipboardShortcuts.savedThemeColor(context);
        int ink = ink(surface);
        // The theme's button color is made for the bar; fall back to plain ink if it would not show.
        int accent = themed != null && Math.abs(light(themed | 0xff000000) - light(surface)) > 0.25f
                ? themed | 0xff000000 : ink;
        return new TidyLook(surface, ink, accent);
    }

    private static float light(int color) {
        return (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f;
    }

    public static int ink(int background) {
        return light(background) > 0.55f ? 0xff141414 : 0xfff4f4f4;
    }
}
