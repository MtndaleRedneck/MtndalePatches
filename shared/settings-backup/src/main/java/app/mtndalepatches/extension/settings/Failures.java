package app.mtndalepatches.extension.settings;

import android.util.Log;

import java.util.HashSet;
import java.util.Set;

/** Puts a failure the patches carry on from into the Android log, once for each place it happens. */
public final class Failures {
    private static final Set<String> SEEN = new HashSet<>();

    private Failures() {}

    public static void log(Throwable failure) {
        String place = new Throwable().getStackTrace()[1].toString();
        synchronized (SEEN) {
            if (!SEEN.add(place)) return;
        }
        Log.w("MtndalePatches", place, failure);
    }
}
