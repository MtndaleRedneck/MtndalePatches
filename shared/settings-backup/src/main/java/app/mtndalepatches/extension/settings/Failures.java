package app.mtndalepatches.extension.settings;

import android.util.Log;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Puts a failure the patches carry on from into the Android log, once for each place it happens. Only class names and
 * code positions are written: an exception's message can hold what the user typed or opened.
 */
public final class Failures {
    private static final Set<String> SEEN = new HashSet<>();

    private static final List<String> RECENT = new ArrayList<>();

    private Failures() {}

    /** The first few failures since the app started, for the report on the settings screen. */
    static List<String> recent() {
        synchronized (SEEN) {
            return new ArrayList<>(RECENT);
        }
    }

    private static final java.util.Map<String, String> NOTES = new java.util.LinkedHashMap<>();

    /** Keeps the latest line for one subject, for the report. Callers pass no typed text. */
    public static void note(String subject, String line) {
        synchronized (SEEN) {
            NOTES.put(subject, line);
        }
    }

    static List<String> notes() {
        synchronized (SEEN) {
            List<String> lines = new ArrayList<>();
            for (java.util.Map.Entry<String, String> note : NOTES.entrySet()) {
                lines.add(note.getKey() + ": " + note.getValue());
            }
            return lines;
        }
    }

    public static void log(Throwable failure) {
        String place = new Throwable().getStackTrace()[1].toString();
        synchronized (SEEN) {
            if (!SEEN.add(place)) return;
        }
        String text = describe(place, failure);
        synchronized (SEEN) {
            if (RECENT.size() < 5) RECENT.add(text.length() > 600 ? text.substring(0, 600) : text);
        }
        Log.w("MtndalePatches", text);
    }

    static String describe(String place, Throwable failure) {
        StringBuilder text = new StringBuilder(place);
        Set<Throwable> told = new HashSet<>();
        for (Throwable cause = failure; cause != null && told.add(cause); cause = cause.getCause()) {
            text.append('\n').append(cause.getClass().getName());
            for (StackTraceElement frame : cause.getStackTrace()) text.append("\n  at ").append(frame);
        }
        return text.toString();
    }
}
