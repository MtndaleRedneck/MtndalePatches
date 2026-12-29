package app.mtndalepatches.extension.swiftkey;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.View;
import app.mtndalepatches.extension.settings.Failures;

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

    /**
     * Colors for the buttons: the fill they sit on, and text and accent chosen against that same fill. The fill is
     * what is drawn there, or else the nearest background from this view up.
     */
    public static TidyLook of(Context context, View from, Integer drawn) {
        Integer themed = ThemeColor.saved(context);
        boolean night = (context.getResources().getConfiguration().uiMode & 0x30) == 0x20;
        // With nothing to read, a light button color means a dark theme, whatever the phone's own mode is.
        int surface = night || themed != null && light(themed | 0xff000000) > 0.45f ? 0xff2b2b2f : 0xfff1f2f4;
        if (drawn != null) surface = drawn;
        for (View at = drawn != null ? null : from; at != null;
                at = at.getParent() instanceof View ? (View) at.getParent() : null) {
            Drawable background = at.getBackground();
            if (background == null || at.getWidth() < 2 || at.getHeight() < 2) continue;
            int color;
            try {
                Bitmap pixel = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(pixel);
                canvas.translate(-2, -at.getHeight() / 2f);
                background.draw(canvas);
                color = pixel.getPixel(0, 0);
                pixel.recycle();
            } catch (RuntimeException unreadable) {
                // One background that can't be drawn here must not cost the button.
                Failures.log(unreadable);
                continue;
            }
            if (Color.alpha(color) > 0x80) {
                surface = color | 0xff000000;
                break;
            }
        }
        int ink = ink(surface);
        // The theme's button color is made for the bar; fall back to plain ink if it would not show.
        int accent = themed != null && Math.abs(light(themed | 0xff000000) - light(surface)) > 0.25f
                ? themed | 0xff000000 : ink;
        return new TidyLook(surface, ink, accent);
    }

    /**
     * The color most of this part of the keyboard is painted in, or null if it can't be read. It is taken from what
     * is drawn, because a theme's background need not belong to any view above the one being covered.
     */
    public static Integer behind(View within, int left, int top, int width, int height) {
        if (width < 8 || height < 8) return null;
        try {
            Bitmap small = Bitmap.createBitmap(width / 4, height / 4, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(small);
            canvas.scale(0.25f, 0.25f);
            // The place is given in the window; drawing starts at the root view, wherever that sits in it.
            View root = within.getRootView();
            int[] origin = new int[2];
            root.getLocationInWindow(origin);
            canvas.translate(origin[0] - left, origin[1] - top);
            root.draw(canvas);
            int[] pixels = new int[small.getWidth() * small.getHeight()];
            small.getPixels(pixels, 0, small.getWidth(), 0, 0, small.getWidth(), small.getHeight());
            small.recycle();
            return common(pixels);
        } catch (RuntimeException unreadable) {
            // A theme picture held on the graphics chip can't be drawn here.
            Failures.log(unreadable);
            return null;
        }
    }

    /** The most frequent nearly-alike color, or null when less than two fifths of the pixels agree on one. */
    static Integer common(int[] pixels) {
        int[] count = new int[1 << 15];
        int best = -1, bestPixel = 0;
        for (int pixel : pixels) {
            if (pixel >>> 24 < 0xf0) continue;
            int key = (pixel >> 9 & 0x7c00) | (pixel >> 6 & 0x3e0) | (pixel >> 3 & 0x1f);
            if (++count[key] > best) {
                best = count[key];
                bestPixel = pixel;
            }
        }
        return best * 5 >= pixels.length * 2 && best > 0 ? bestPixel | 0xff000000 : null;
    }

    private static float light(int color) {
        return (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f;
    }

    public static int ink(int background) {
        return light(background) > 0.55f ? 0xff141414 : 0xfff4f4f4;
    }
}
