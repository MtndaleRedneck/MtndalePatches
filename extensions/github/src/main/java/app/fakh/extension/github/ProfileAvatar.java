/*
 * MtndalePatches. SPDX-License-Identifier: GPL-3.0-only
 */
package app.fakh.extension.github;

import app.mtndalepatches.extension.settings.Failures;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.Log;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Draws the signed-in user's picture as the icon of the Profile tab. The bar takes only icon resources, so the tab
 * is given an empty one and the picture is laid over it. Until the picture has loaded, the person icon shows.
 * Portrait bar only.
 */
public final class ProfileAvatar {
    private static final WeakHashMap<View, Picture> BARS = new WeakHashMap<>();
    private static Bitmap bitmap;
    private static String loadedFor;
    /** The login the shown picture belongs to: one account's picture is never drawn for another. */
    private static String bitmapFor;
    private static boolean watching;

    private ProfileAvatar() {
    }

    public static void watch(Application application) {
        if (watching) return;
        watching = true;
        // The last picture, so that the Profile tab can be built without the person icon under it.
        bitmap = BitmapFactory.decodeFile(cache(application).getPath());
        bitmapFor = owner(application).getString("login", null);
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity activity) {
                View root = activity.getWindow().getDecorView();
                root.post(() -> attach(activity));
                root.postDelayed(() -> attach(activity), 1500);
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { ExtraTab.refreshProfileIcon(); }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    private static File cache(Context context) {
        return new File(context.getFilesDir(), "fakh_profile_avatar.png");
    }

    private static SharedPreferences owner(Context context) {
        return context.getSharedPreferences("fakh_profile_avatar", Context.MODE_PRIVATE);
    }

    /** Whether the picture is drawn as the Profile tab's icon: it is loaded, on the portrait bar. */
    static boolean covers(Context context) {
        String login = ExtraTab.login();
        return bitmap != null && (login == null || login.equals(bitmapFor))
                && context.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
    }

    private static void attach(Activity activity) {
        try {
            View bar = activity.findViewById(activity.getResources().getIdentifier(
                    "navigation_bar", "id", activity.getPackageName()));
            if (bar == null) return;
            Picture picture = BARS.get(bar);
            if (picture == null) {
                picture = new Picture(bar);
                BARS.put(bar, picture);
                bar.getOverlay().add(picture);
                Picture added = picture;
                bar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> added.setBounds(0, 0, r - l, b - t));
            }
            picture.setBounds(0, 0, bar.getWidth(), bar.getHeight());
            load(activity, bar);
            bar.invalidate();
        } catch (RuntimeException error) {
            Failures.log(error);
        }
    }

    private static void load(Activity activity, View bar) {
        String login = ExtraTab.login();
        if (login == null || !login.matches("[A-Za-z0-9-]+")) return;
        if (bitmap != null && !login.equals(bitmapFor)) {
            // Another account: its own picture, or until it has loaded the person icon.
            bitmap = null;
            ExtraTab.refreshProfileIcon();
            bar.invalidate();
        }
        if (login.equals(loadedFor)) return;
        loadedFor = login;
        new Thread(() -> {
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(
                        "https://github.com/" + login + ".png?size=96").openConnection();
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);
                try (InputStream in = connection.getInputStream()) {
                    Bitmap loaded = BitmapFactory.decodeStream(in);
                    if (loaded == null) return;
                    activity.runOnUiThread(() -> {
                        // The account may have changed while this was loading.
                        if (!login.equals(loadedFor)) return;
                        try (OutputStream out = new FileOutputStream(cache(activity))) {
                            loaded.compress(Bitmap.CompressFormat.PNG, 100, out);
                            owner(activity).edit().putString("login", login).apply();
                        } catch (Exception failure) {
                            Failures.log(failure);
                        }
                        bitmap = loaded;
                        bitmapFor = login;
                        ExtraTab.refreshProfileIcon();
                        bar.invalidate();
                    });
                } finally {
                    connection.disconnect();
                }
            } catch (Exception failure) {
                loadedFor = null;
                Failures.log(failure);
            }
        }).start();
    }

    private static final class Picture extends Drawable {
        private final View bar;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);

        Picture(View bar) {
            this.bar = bar;
        }

        @Override public void draw(Canvas canvas) {
            Bitmap picture = bitmap;
            List<Object> tabs = NavigationBar.shownTabs;
            if (picture == null || tabs == null
                    || bar.getResources().getConfiguration().orientation != Configuration.ORIENTATION_PORTRAIT) return;
            int index = -1;
            for (int i = 0; i < tabs.size(); i++) {
                if ("Profile".equals(String.valueOf(tabs.get(i)))) index = i;
            }
            if (index < 0) return;
            float density = bar.getResources().getDisplayMetrics().density;
            float gap = 8 * density;
            float width = bar.getWidth() - bar.getPaddingLeft() - bar.getPaddingRight();
            float item = (width - gap * (tabs.size() - 1)) / tabs.size();
            float x = bar.getPaddingLeft() + index * (item + gap) + item / 2;
            if (bar.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) x = bar.getWidth() - x;
            float y = bar.getPaddingTop() + NavigationBar.iconCenterDp(bar) * density;
            // The other icons are about 20dp across inside their 24dp box.
            float radius = 10 * density;
            BitmapShader shader = new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix matrix = new Matrix();
            float scale = 2 * radius / Math.min(picture.getWidth(), picture.getHeight());
            matrix.setScale(scale, scale);
            matrix.postTranslate(x - radius, y - radius);
            shader.setLocalMatrix(matrix);
            paint.setShader(shader);
            canvas.drawCircle(x, y, radius, paint);
            if (index == NavigationBar.selected()) {
                ring.setStyle(Paint.Style.STROKE);
                ring.setStrokeWidth(2 * density);
                boolean night = app.mtndalepatches.extension.github.LocalOptions.darkMode(bar.getContext());
                ring.setColor(night ? Color.WHITE : Color.BLACK);
                canvas.drawCircle(x, y, radius + density, ring);
            }
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
