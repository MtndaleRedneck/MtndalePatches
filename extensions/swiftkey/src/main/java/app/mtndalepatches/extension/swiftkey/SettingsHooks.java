package app.mtndalepatches.extension.swiftkey;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.Menu;
import android.view.MenuItem;
import java.lang.reflect.Proxy;

public final class SettingsHooks {
    private static final String STOCK_SETTINGS = "com.touchtype.materialsettingsx.NavigationActivity";
    private static final int MODE_ITEM = 0x4d544e44;
    private static final String ENTRY_KEY = "mtndale_patch_settings";

    private SettingsHooks() {}

    public static Context wrapSettingsContext(Activity activity, Context base) {
        if (!STOCK_SETTINGS.equals(activity.getClass().getName())) return base;
        SharedPreferences prefs = PatchPreferences.get(base);
        if (!prefs.contains(PatchPreferences.SETTINGS_DARK)) return base;
        Configuration override = new Configuration();
        int mode = base.getResources().getConfiguration().uiMode;
        override.uiMode = (mode & ~Configuration.UI_MODE_NIGHT_MASK) | (prefs.getBoolean(PatchPreferences.SETTINGS_DARK, false)
            ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return base.createConfigurationContext(override);
    }

    public static void installSettingsEntry(Object fragment) {
        try {
            ClassLoader loader = fragment.getClass().getClassLoader();
            Class<?> pref = Class.forName("androidx.preference.Preference", false, loader);
            Class<?> listener = Class.forName("oa.k", false, loader);
            Class<?> preferenceHost = Class.forName("oa.r", false, loader);
            Activity activity = (Activity) fragment.getClass().getMethod("getActivity").invoke(fragment);
            if (activity == null) return;
            Object manager = preferenceHost.getField("b").get(fragment);
            Object screen = manager.getClass().getField("g").get(manager);
            if (screen == null || screen.getClass().getMethod("H", CharSequence.class).invoke(screen, ENTRY_KEY) != null) return;
            Object row = pref.getConstructor(Context.class, AttributeSet.class).newInstance(activity, null);
            pref.getField("l").set(row, ENTRY_KEY);
            pref.getField("g").setInt(row, -100);
            pref.getMethod("B", CharSequence.class).invoke(row, "Patch settings");
            pref.getField("f").set(row, Proxy.newProxyInstance(loader, new Class<?>[] {listener}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "equals": return args != null && proxy == args[0];
                    case "hashCode": return System.identityHashCode(proxy);
                    case "toString": return "MtndaleSettingsEntry";
                    default: activity.startActivity(new Intent(activity, PatchSettingsActivity.class)); return null;
                }
            }));
            screen.getClass().getMethod("G", pref).invoke(screen, row);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Do not add a broken row on an unexpected settings screen.
        }
    }

    public static void addThemeItem(Activity activity, Menu menu) {
        if (menu.findItem(MODE_ITEM) != null) return;
        boolean dark = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        MenuItem item = menu.add(Menu.NONE, MODE_ITEM, Menu.NONE, dark ? "Use light settings" : "Use dark settings");
        item.setIcon(new SunIcon(dark ? Color.WHITE : Color.BLACK));
        item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        item.setOnMenuItemClickListener(clicked -> {
            PatchPreferences.get(activity).edit().putBoolean(PatchPreferences.SETTINGS_DARK, !dark).apply();
            activity.recreate();
            return true;
        });
    }

    private static final class SunIcon extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        SunIcon(int color) { paint.setColor(color); paint.setStyle(Paint.Style.STROKE); }
        @Override public void draw(Canvas canvas) {
            float cx = getBounds().exactCenterX(), cy = getBounds().exactCenterY();
            float unit = Math.min(getBounds().width(), getBounds().height()) / 24f;
            paint.setStrokeWidth(1.6f * unit);
            canvas.drawCircle(cx, cy, 5 * unit, paint);
            for (int i = 0; i < 8; i++) {
                double angle = Math.PI * i / 4;
                float dx = (float)Math.cos(angle) * unit, dy = (float)Math.sin(angle) * unit;
                canvas.drawLine(cx + dx * 8, cy + dy * 8, cx + dx * 10.5f, cy + dy * 10.5f, paint);
            }
        }
        @Override public int getIntrinsicWidth() { return 24; }
        @Override public int getIntrinsicHeight() { return 24; }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
