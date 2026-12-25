package app.mtndalepatches.extension.github;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import java.util.List;

/** Uses the preferred browser's in-app overlay without touching its credentials or cookie store. */
public final class IssueTabs {
    private IssueTabs() {}

    static boolean isGitHubIssueForm(Uri uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme())
            || !"github.com".equalsIgnoreCase(uri.getEncodedAuthority())) return false;
        List<String> path = uri.getPathSegments();
        return (path.size() == 4 || path.size() == 5)
            && path.get(0).matches("[A-Za-z0-9-]+")
            && path.get(1).matches("[A-Za-z0-9._-]+")
            && !"..".equals(path.get(1)) && !".".equals(path.get(1))
            && "issues".equals(path.get(2)) && "new".equals(path.get(3))
            && (path.size() == 4 || "choose".equals(path.get(4)));
    }

    public static boolean tryOpen(Activity activity, Uri uri) {
        if (!isGitHubIssueForm(uri)) return false;
        PackageManager pm = activity.getPackageManager();
        try {
            // Resolve the actual issue URL; if Android prefers the app or a chooser, leave stock behavior.
            Intent probe = new Intent(Intent.ACTION_VIEW, uri)
                .addCategory(Intent.CATEGORY_BROWSABLE);
            ResolveInfo target = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY);
            if (target == null || target.activityInfo == null) return false;
            String browser = target.activityInfo.packageName;
            if (activity.getPackageName().equals(browser)) return false;
            Intent service = new Intent("android.support.customtabs.action.CustomTabsService").setPackage(browser);
            if (pm.resolveService(service, 0) == null) return false;
            Bundle options = new Bundle();
            options.putBinder("android.support.customtabs.extra.SESSION", null);
            options.putInt("android.support.customtabs.extra.TITLE_VISIBILITY", 1);
            Intent open = new Intent(Intent.ACTION_VIEW, uri)
                .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(browser).putExtras(options);
            activity.startActivity(open);
            return true;
        } catch (ActivityNotFoundException | SecurityException ignored) {
            return false;
        }
    }
}
