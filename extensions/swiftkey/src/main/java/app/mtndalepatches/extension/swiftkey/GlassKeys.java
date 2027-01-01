package app.mtndalepatches.extension.swiftkey;

import android.app.Application;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;

import java.util.WeakHashMap;

import app.mtndalepatches.extension.settings.Failures;

/**
 * Glass key faces, drawn in place of the theme's. The theme keeps its background and its letters; only the face
 * behind each letter changes, and only where the theme paints one (so, with key borders on). Plain canvas work,
 * on the UI thread.
 */
public final class GlassKeys {
    private GlassKeys() {}

    /** The looks, in the order they are offered. The first is off. */
    static final String[] NAMES = {"Off", "Clear", "Frosted", "Smoked", "Blue", "Orange rim", "Theme glow"};

    // Top and bottom of the body, then the bright and the soft end of the rim. "Theme glow" takes its colour
    // from the theme instead.
    private static final int[][] LOOKS = {
        {0x38FFFFFF, 0x14FFFFFF, 0xE6FFFFFF, 0x40FFFFFF},
        {0x80FFFFFF, 0x59FFFFFF, 0xF2FFFFFF, 0x73FFFFFF},
        {0x590A0E16, 0x800A0E16, 0x99FFFFFF, 0x1AFFFFFF},
        {0x663D8BFF, 0x3D1E5BD8, 0xF29CC8FF, 0x663D8BFF},
        {0x2EFFFFFF, 0x14FF8A00, 0xFFFF9F1C, 0x80FF6A00},
    };
    private static final int GLOW = 6;

    private static final Paint BODY = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint SHEEN = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint RIM = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF FACE = new RectF();
    /** For each theme face: how far inside its bounds it paints, measured once per size. */
    private static final WeakHashMap<Drawable, Measured> FACES = new WeakHashMap<>();
    private static Context application;

    private static final class Measured {
        int width, height;
        /** Null when nothing is painted there. */
        Rect inset;
    }

    /** True when the key has been drawn; false leaves it to SwiftKey. */
    public static boolean draw(LayerDrawable key, Canvas canvas) {
        try {
            int look = look();
            if (look == 0 || key.getNumberOfLayers() < 2) return false;
            Drawable face = key.getDrawable(0);
            Rect bounds = face.getBounds();
            Rect inset = inset(face, bounds);
            if (inset == null) return false;
            FACE.set(bounds.left + inset.left, bounds.top + inset.top,
                    bounds.right - inset.right, bounds.bottom - inset.bottom);
            boolean pressed = false;
            for (int state : key.getState()) pressed |= state == android.R.attr.state_pressed;
            glass(canvas, look, pressed);
            for (int i = 1; i < key.getNumberOfLayers(); i++) key.getDrawable(i).draw(canvas);
            return true;
        } catch (RuntimeException failure) {
            Failures.log(failure);
            return false;
        }
    }

    private static int look() {
        if (application == null) {
            try {
                application = (Application) Class.forName("android.app.ActivityThread")
                        .getMethod("currentApplication").invoke(null);
            } catch (ReflectiveOperationException unavailable) {
                Failures.log(unavailable);
            }
            if (application == null) return 0;
        }
        int look = PatchPreferences.get(application).getInt(PatchPreferences.GLASS_KEYS, 0);
        return look > 0 && look < NAMES.length ? look : 0;
    }

    private static Rect inset(Drawable face, Rect bounds) {
        int width = bounds.width(), height = bounds.height();
        if (width <= 0 || height <= 0) return null;
        Measured known = FACES.get(face);
        if (known != null && known.width == width && known.height == height) return known.inset;
        if (known == null) FACES.put(face, known = new Measured());
        known.width = width;
        known.height = height;
        known.inset = measure(face, bounds);
        return known.inset;
    }

    /** Paints the face small, off screen, and finds the box it covers. */
    private static Rect measure(Drawable face, Rect bounds) {
        float scale = Math.min(1f, 64f / Math.max(bounds.width(), bounds.height()));
        int width = Math.max(1, Math.round(bounds.width() * scale));
        int height = Math.max(1, Math.round(bounds.height() * scale));
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.scale(scale, scale);
        canvas.translate(-bounds.left, -bounds.top);
        face.draw(canvas);
        int left = width, top = height, right = -1, bottom = -1;
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1);
            for (int x = 0; x < width; x++) {
                if (row[x] >>> 24 < 32) continue;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = y;
            }
        }
        bitmap.recycle();
        // A thin line, such as a divider, is not a key face.
        if (right - left < width / 3 || bottom - top < height / 3) return null;
        return new Rect(Math.round(left / scale), Math.round(top / scale),
                Math.round((width - 1 - right) / scale), Math.round((height - 1 - bottom) / scale));
    }

    private static void glass(Canvas canvas, int look, boolean pressed) {
        float density = Resources.getSystem().getDisplayMetrics().density;
        float round = Math.min(9 * density, FACE.height() * 0.24f);
        int top, bottom, bright, soft;
        if (look == GLOW) {
            Integer theme = ThemeColor.live();
            int color = (theme == null ? 0xFFFFFF : theme) & 0xFFFFFF;
            top = 0x47000000 | color;
            bottom = 0x1F000000 | color;
            bright = 0xF2000000 | color;
            soft = 0x59000000 | color;
        } else {
            int[] colors = LOOKS[look - 1];
            top = colors[0];
            bottom = colors[1];
            bright = colors[2];
            soft = colors[3];
        }
        BODY.setShader(new LinearGradient(0, FACE.top, 0, FACE.bottom, top, bottom, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(FACE, round, round, BODY);
        // The light catching the upper half.
        SHEEN.setShader(new LinearGradient(0, FACE.top, 0, FACE.centerY(), pressed ? 0x8CFFFFFF : 0x40FFFFFF,
                0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(FACE, round, round, SHEEN);
        // A rim, bright where the light enters (top left) and again, fainter, where it leaves.
        float line = (pressed ? 2f : 1.2f) * density;
        RIM.setStyle(Paint.Style.STROKE);
        RIM.setStrokeWidth(line);
        RIM.setShader(new LinearGradient(FACE.left, FACE.top, FACE.right, FACE.bottom,
                new int[] {bright, soft, soft, bright & 0x00FFFFFF | 0x99000000},
                new float[] {0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP));
        FACE.inset(line / 2, line / 2);
        canvas.drawRoundRect(FACE, round - line / 2, round - line / 2, RIM);
    }
}
