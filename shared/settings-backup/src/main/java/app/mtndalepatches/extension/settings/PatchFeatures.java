package app.mtndalepatches.extension.settings;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

public final class PatchFeatures {
    public static final String SWIFTKEY_CLIPBOARD = "app.mtndalepatches.enabled.swiftkey.clipboard";
    public static final String SWIFTKEY_AI = "app.mtndalepatches.enabled.swiftkey.ai";
    public static final String GITHUB_DIM = "app.mtndalepatches.enabled.github.dim";
    public static final String GITHUB_BACKUP = "app.mtndalepatches.enabled.github.backup";
    private PatchFeatures() {}

    public static boolean installed(Context context, String marker) {
        try {
            ApplicationInfo app = context.getPackageManager().getApplicationInfo(context.getPackageName(), PackageManager.GET_META_DATA);
            return app.metaData != null && app.metaData.getBoolean(marker, false);
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) { return false; }
    }
}
