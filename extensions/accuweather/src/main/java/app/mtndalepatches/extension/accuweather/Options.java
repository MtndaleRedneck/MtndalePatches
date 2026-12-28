package app.mtndalepatches.extension.accuweather;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.LinkedHashMap;
import java.util.Map;

/** AccuWeather's switches. All start on, which is what the patches did before they could be switched. */
public final class Options {
    static final String SETTINGS_DARK = "settings_dark";
    static final String HUMIDITY = "hide_indoor_humidity";
    static final String AIR = "hide_air_quality";
    static final String VISIBILITY = "hide_visibility";
    static final String CEILING = "hide_cloud_ceiling";
    static final String UV = "hide_uv_sun_tab";
    static final String SCHOOL = "hide_school_tab";
    static final String PETS = "hide_pets_tab";
    static final String TOP_NEWS = "hide_top_weather_news";
    static final String TRENDING = "hide_trending_today";
    static final String ADS = "remove_ads";
    static final String ANALYTICS = "analytics_off";
    static final String CRASHES = "crash_reporting_off";

    /** Folder, key, title and note of every switch, in the order shown. */
    static final String[][] SWITCHES = {
        {"Detail rows", HUMIDITY, "Hide Indoor Humidity", ""},
        {"Detail rows", AIR, "Hide Air Quality", ""},
        {"Detail rows", VISIBILITY, "Hide Visibility", ""},
        {"Detail rows", CEILING, "Hide Cloud Ceiling", ""},
        {"Tabs", UV, "Hide UV & Sun tab", ""},
        {"Tabs", SCHOOL, "Hide School tab", ""},
        {"Tabs", PETS, "Hide Pets tab", ""},
        {"News cards", TOP_NEWS, "Hide Top Weather News", ""},
        {"News cards", TRENDING, "Hide Trending Today", ""},
        {"Ads and privacy", ADS, "Remove ads", "Stop ads from loading."},
        {"Ads and privacy", ANALYTICS, "Turn off analytics", "Stop usage analytics."},
        {"Ads and privacy", CRASHES, "Turn off crash reporting", "Stop sending crash reports to AccuWeather."},
    };

    private static volatile Context app;

    private Options() {}

    static void start(Context context) { app = context; }

    static Context context() { return app; }

    static SharedPreferences store(Context context) {
        return context.getSharedPreferences("mtndale_accuweather", Context.MODE_PRIVATE);
    }

    static Map<String, Boolean> defaults() {
        Map<String, Boolean> defaults = new LinkedHashMap<>();
        for (String[] item : SWITCHES) defaults.put(item[1], true);
        return defaults;
    }

    private static boolean on(String key) {
        Context context = app;
        try {
            return context == null || store(context).getBoolean(key, true);
        } catch (RuntimeException unavailable) {
            return true;
        }
    }

    public static boolean removeAds() { return on(ADS); }
    public static boolean analyticsOff() { return on(ANALYTICS); }
    public static boolean crashReportingOff() { return on(CRASHES); }

    /** The built-in Today screen's rows, numbered in the order the patch finds their names. */
    public static boolean hidesRow(int row) {
        return on(row == 0 ? HUMIDITY : row == 1 ? VISIBILITY : row == 2 ? CEILING : AIR);
    }

    /** Puts the current switches in front of a script for the app's web pages. */
    public static String withSwitches(String script) {
        StringBuilder text = new StringBuilder("window.__mtndaleSwitches={");
        for (String[] item : SWITCHES) text.append(item[1]).append(':').append(on(item[1])).append(',');
        return text.append("};\n").append(script).toString();
    }
}
