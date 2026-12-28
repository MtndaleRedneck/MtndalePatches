package app.mtndalepatches.extension.accuweather;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;

/** The "Mtndale Patches" row at the top of AccuWeather's Settings. */
public final class Menu {
    private static volatile Object row;

    private Menu() {}

    /** Remembers our row, built anew each time Settings opens. */
    public static void added(Object item) { row = item; }

    /** Opens our screen when the tapped row is ours, so the app opens nothing of its own. */
    public static boolean open(Object item) {
        return item == row && show();
    }

    /**
     * The web page's row asks for this one address. Every request for it is kept from loading, and our screen opens
     * only when a tap on AccuWeather's own page, not a frame inside it, asked.
     */
    public static boolean page(WebView view, WebResourceRequest request) {
        if (!"mtndale://patches".equals(String.valueOf(request.getUrl()))) return false;
        if (request.isForMainFrame() && request.hasGesture() && ours(view.getUrl())) show();
        return true;
    }

    private static boolean ours(String page) {
        if (page == null) return false;
        Uri address = Uri.parse(page);
        String host = address.getHost();
        return "https".equals(address.getScheme()) && host != null
                && (host.equals("accuweather.com") || host.endsWith(".accuweather.com"));
    }

    private static boolean show() {
        Context context = Options.context();
        if (context == null) return false;
        context.startActivity(new Intent(context, PatchSettings.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return true;
    }
}
