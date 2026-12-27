package app.mtndalepatches.extension.swiftkey;

import app.mtndalepatches.extension.settings.Failures;
import android.app.Activity;
import android.app.Application;
import android.app.UiModeManager;
import android.os.Build;
import android.os.Bundle;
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
import app.mtndalepatches.extension.settings.PatchIcon;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.WeakHashMap;

public final class SettingsHooks {
    private static final String STOCK_SETTINGS = "com.touchtype.materialsettingsx.NavigationActivity";
    private static final int MODE_ITEM = 0x4d544e44;
    private static final String ENTRY_KEY = "mtndale_patch_settings";

    private SettingsHooks() {}

    public static Context wrapSettingsContext(Activity activity, Context base) {
        if (Build.VERSION.SDK_INT >= 31 || !STOCK_SETTINGS.equals(activity.getClass().getName())) return base;
        SharedPreferences prefs = PatchPreferences.get(base);
        if (!prefs.contains(PatchPreferences.SETTINGS_DARK)) return base;
        Configuration override = new Configuration();
        int mode = base.getResources().getConfiguration().uiMode;
        override.uiMode = (mode & ~Configuration.UI_MODE_NIGHT_MASK) | (prefs.getBoolean(PatchPreferences.SETTINGS_DARK, false)
            ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return base.createConfigurationContext(override);
    }

    // The preference library inside SwiftKey is renamed, so the patch finds each member and fills its name in here.
    private static String listenerClassName() { return ""; }
    private static String hostClassName() { return ""; }
    private static String managerFieldName() { return ""; }
    private static String screenFieldName() { return ""; }
    private static String findName() { return ""; }
    private static String addName() { return ""; }
    private static String keyFieldName() { return ""; }
    private static String orderFieldName() { return ""; }
    private static String titleName() { return ""; }
    private static String iconFieldName() { return ""; }
    private static String listenerFieldName() { return ""; }

    public static void installSettingsEntry(Object fragment) {
        // The crash report is offered over these screens, possibly before the keyboard has built its feedback.
        app.mtndalepatches.extension.settings.CrashReporter.touched = ClipboardShortcuts::vibrateLikeAKey;
        try {
            ClassLoader loader = fragment.getClass().getClassLoader();
            Class<?> pref = Class.forName("androidx.preference.Preference", false, loader);
            Class<?> listener = Class.forName(listenerClassName(), false, loader);
            Class<?> preferenceHost = Class.forName(hostClassName(), false, loader);
            Activity activity = (Activity) fragment.getClass().getMethod("getActivity").invoke(fragment);
            if (activity == null) return;
            Object manager = preferenceHost.getField(managerFieldName()).get(fragment);
            Object screen = manager.getClass().getField(screenFieldName()).get(manager);
            if (screen == null || screen.getClass().getMethod(findName(), CharSequence.class).invoke(screen, ENTRY_KEY) != null) return;
            Object row = pref.getConstructor(Context.class, AttributeSet.class).newInstance(activity, null);
            pref.getField(keyFieldName()).set(row, ENTRY_KEY);
            pref.getField(orderFieldName()).setInt(row, -100);
            pref.getMethod(titleName(), CharSequence.class).invoke(row, "Mtndale Patches");
            Field icon = pref.getDeclaredField(iconFieldName());
            icon.setAccessible(true);
            icon.set(row, new PatchIcon(activity.getResources().getDisplayMetrics().density));
            pref.getField(listenerFieldName()).set(row, Proxy.newProxyInstance(loader, new Class<?>[] {listener}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "equals": return args != null && proxy == args[0];
                    case "hashCode": return System.identityHashCode(proxy);
                    case "toString": return "MtndaleSettingsEntry";
                    default:
                        ClipboardShortcuts.vibrateLikeAKey(activity.getWindow().getDecorView());
                        activity.startActivity(new Intent(activity, PatchSettingsActivity.class));
                        return null;
                }
            }));
            screen.getClass().getMethod(addName(), pref).invoke(screen, row);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            // Do not add a broken row on an unexpected settings screen.
        }
    }

    // Appearance each open settings page was drawn with, so a change made elsewhere redraws it.
    private static final Map<Activity, Boolean> DRAWN = new WeakHashMap<>();
    private static boolean watching;

    private static void watchAppearance(Activity activity, boolean dark) {
        DRAWN.put(activity, dark);
        if (watching) return;
        watching = true;
        activity.getApplication().registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity resumed) {
                Boolean drawn = DRAWN.get(resumed);
                SharedPreferences prefs = PatchPreferences.get(resumed);
                if (drawn == null || !prefs.contains(PatchPreferences.SETTINGS_DARK)) return;
                if (prefs.getBoolean(PatchPreferences.SETTINGS_DARK, drawn) != drawn) {
                    DRAWN.remove(resumed);
                    resumed.recreate();
                }
            }
            @Override public void onActivityCreated(Activity a, Bundle state) {}
            @Override public void onActivityStarted(Activity a) {}
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle state) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }

    public static void addThemeItem(Activity activity, Menu menu) {
        if (menu.findItem(MODE_ITEM) != null) return;
        SharedPreferences saved = PatchPreferences.get(activity);
        if (saved.contains(PatchPreferences.SETTINGS_DARK)) {
            applyNightMode(activity, saved.getBoolean(PatchPreferences.SETTINGS_DARK, false));
        }
        boolean dark = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        watchAppearance(activity, dark);
        MenuItem item = menu.add(Menu.NONE, MODE_ITEM, Menu.NONE, dark ? "Use light settings" : "Use dark settings");
        item.setIcon(new SunIcon(dark ? Color.WHITE : Color.BLACK,
            Math.round(24 * activity.getResources().getDisplayMetrics().density)));
        item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        item.setOnMenuItemClickListener(clicked -> {
            ClipboardShortcuts.vibrateLikeAKey(activity.getWindow().getDecorView());
            PatchPreferences.get(activity).edit().putBoolean(PatchPreferences.SETTINGS_DARK, !dark).apply();
            applyNightMode(activity, !dark);
            activity.recreate();
            return true;
        });
    }

    /**
     * AppCompat puts its own night mode back over whatever context a page is given. It follows the app's
     * night mode, which Android 12 and later let an app set for itself and keep across restarts.
     */
    private static void applyNightMode(Context context, boolean dark) {
        if (Build.VERSION.SDK_INT < 31) return;
        UiModeManager modes = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
        if (modes != null) modes.setApplicationNightMode(dark ? UiModeManager.MODE_NIGHT_YES : UiModeManager.MODE_NIGHT_NO);
    }

    private static final class SunIcon extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int size;
        SunIcon(int color, int size) { this.size = size; paint.setColor(color); paint.setStyle(Paint.Style.STROKE); }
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
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
