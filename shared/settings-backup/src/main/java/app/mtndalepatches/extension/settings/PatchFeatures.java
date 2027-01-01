package app.mtndalepatches.extension.settings;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

public final class PatchFeatures {
    public static final String SWIFTKEY_CLIPBOARD = "app.mtndalepatches.enabled.swiftkey.clipboard";
    public static final String SWIFTKEY_AI = "app.mtndalepatches.enabled.swiftkey.ai";
    public static final String SWIFTKEY_PASSWORD = "app.mtndalepatches.enabled.swiftkey.password";
    public static final String SWIFTKEY_PANEL = "app.mtndalepatches.enabled.swiftkey.panel";
    public static final String SWIFTKEY_GLASS = "app.mtndalepatches.enabled.swiftkey.glass";
    public static final String SWIFTKEY_SAVE_WORD = "app.mtndalepatches.enabled.swiftkey.saveword";
    public static final String SWIFTKEY_UNDO_REDO = "app.mtndalepatches.enabled.swiftkey.undoredo";
    public static final String SWIFTKEY_VOICE = "app.mtndalepatches.enabled.swiftkey.voice";
    public static final String SWIFTKEY_TELEMETRY = "app.mtndalepatches.enabled.swiftkey.telemetry";
    public static final String GITHUB_HOME = "app.mtndalepatches.enabled.github.home";
    public static final String GITHUB_ZOOM = "app.mtndalepatches.enabled.github.zoom";
    public static final String GITHUB_HAPTICS = "app.mtndalepatches.enabled.github.haptics";
    public static final String GITHUB_DIM = "app.mtndalepatches.enabled.github.dim";
    public static final String GITHUB_BACKUP = "app.mtndalepatches.enabled.github.backup";
    private PatchFeatures() {}

    public static boolean installed(Context context, String marker) {
        try {
            ApplicationInfo app = context.getPackageManager().getApplicationInfo(context.getPackageName(), PackageManager.GET_META_DATA);
            return app.metaData != null && app.metaData.getBoolean(marker, false);
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            Failures.log(unavailable);
            return false;
        }
    }
}
