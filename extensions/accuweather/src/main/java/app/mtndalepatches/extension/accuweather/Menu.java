package app.mtndalepatches.extension.accuweather;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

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

    /** The same for the web page's row, which asks for this one address. */
    public static boolean page(Uri address) {
        return address != null && "mtndale://patches".equals(address.toString()) && show();
    }

    private static boolean show() {
        Context context = Options.context();
        if (context == null) return false;
        context.startActivity(new Intent(context, PatchSettings.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return true;
    }
}
