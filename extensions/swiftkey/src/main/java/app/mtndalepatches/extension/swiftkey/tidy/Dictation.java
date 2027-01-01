package app.mtndalepatches.extension.swiftkey.tidy;

import android.inputmethodservice.InputMethodService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.SpeechRecognizer;
import android.view.inputmethod.InputConnection;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

import app.mtndalepatches.extension.settings.Failures;
import app.mtndalepatches.extension.swiftkey.VoiceBar;

/**
 * The two things the new voice typing does around SwiftKey's own dictation, on the main thread only.
 *
 * A stop asks SwiftKey's recognizer to finish and leaves SwiftKey listening, so SwiftKey writes the last words
 * itself. A dictation belongs to the listener, field and editor it started in. It ends when the editor starts or
 * finishes, or when the field that held its words is emptied, as when a message is sent: the words already sent
 * must not be written again.
 */
public final class Dictation {
    private Dictation() {}

    /** Set by the voice service when a session starts under the new way; the one setting for that session. */
    public static final String FRESH = "app.mtndale.fresh";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<InputMethodService> keyboard = new WeakReference<>(null);
    private static WeakReference<SpeechRecognizer> recognizer = new WeakReference<>(null);
    private static WeakReference<InputConnection> bound = new WeakReference<>(null);
    private static WeakReference<Object> heard = new WeakReference<>(null);
    private static final Gone gone = new Gone();
    /** `fresh` is the one setting of the current dictation; `over` means nothing more of it may be written. */
    private static boolean fresh, over;
    /** The dictation is running or writing its last words, whatever the voice row shows. */
    private static boolean active;
    /** Which of SwiftKey's recognizer holders made the newest one. */
    private static WeakReference<Object> holder = new WeakReference<>(null);
    /** Goes up whenever an editor starts, restarts or finishes, whatever its view or connection. */
    private static int editor;
    private static int editorThen;
    /** Goes up with each recognizer and dictation, so a late look or stop belongs to no other one. */
    private static int number;
    private static final long WATCH_MS = 250;
    private static final Runnable watch = new Runnable() {
        @Override public void run() {
            try {
                if (!fresh || over || !active) return;
                check();
                if (!over) MAIN.postDelayed(this, WATCH_MS);
            } catch (RuntimeException failure) {
                Failures.log(failure);
            }
        }
    };

    public static void inputStarted(InputMethodService service) {
        keyboard = new WeakReference<>(service);
        leave();
    }

    public static void inputFinished() { leave(); }

    private static void leave() {
        editor++;
        VoiceBar.editorChanged();
        end();
    }

    /** Only the newest recognizer's listener is heard at all; every callback asks first. */
    public static boolean current(Object listener) { return listener == heard.get(); }

    /** SwiftKey is about to set up a new recognizer. */
    public static void starting(Object owner, SpeechRecognizer made, Object listener) {
        holder = new WeakReference<>(owner);
        active = false;
        number++;
        heard = new WeakReference<>(listener);
        recognizer = new WeakReference<>(made);
        fresh = false;
        editorThen = editor;
        bound = new WeakReference<>(field());
        VoiceBar.starting();
    }

    private static InputConnection field() {
        InputMethodService service = keyboard.get();
        return service == null ? null : service.getCurrentInputConnection();
    }

    /** The service is ready for speech. */
    public static void listening(Object listener, Bundle params) {
        try {
            number++;
            gone.reset();
            over = false;
            active = true;
            fresh = params != null && params.getBoolean(FRESH);
            VoiceBar.apply(fresh);
            MAIN.removeCallbacks(watch);
            if (!fresh) return;
            // The field this was started in may be gone by the time the service is ready.
            if (editor != editorThen || bound.get() == null || bound.get() != field()) end();
            else MAIN.postDelayed(watch, WATCH_MS);
        } catch (RuntimeException failure) {
            Failures.log(failure);
        }
    }

    /** The setting the voice row follows: the running dictation's own, or else the switch. */
    public static boolean shows(boolean switched) { return active ? fresh : switched; }

    /**
     * The newest dictation is over: SwiftKey's listener heard its end, or its recognizer was thrown away. Its
     * listener and recognizer are retired, so nothing late from either gets through.
     */
    public static void finished() {
        active = false;
        number++;
        heard = new WeakReference<>(null);
        recognizer = new WeakReference<>(null);
        try {
            VoiceBar.ended();
        } catch (RuntimeException failure) {
            Failures.log(failure);
        }
    }

    /** A holder throws its recognizer away. An older holder's says nothing about the newest dictation. */
    public static void tornDown(Object owner) {
        if (owner == holder.get()) finished();
    }

    /**
     * No more words from this dictation. Its own recognizer is cancelled and SwiftKey is told it finished with
     * nothing, so SwiftKey clears up as it does at any end, whatever is on screen by then.
     */
    private static void end() {
        if (!fresh || over) return;
        over = true;
        int which = number;
        MAIN.post(() -> {
            // Already over, or replaced by a newer one.
            if (which != number || !active) return;
            try {
                SpeechRecognizer made = recognizer.get();
                if (made != null) made.cancel();
            } catch (RuntimeException failure) {
                Failures.log(failure);
            }
            Object listener = heard.get();
            try {
                if (listener instanceof RecognitionListener) ((RecognitionListener) listener).onResults(new Bundle());
            } catch (RuntimeException failure) {
                Failures.log(failure);
            }
            // The hooks on that call retire it; this covers a listener that was already gone.
            if (which == number) finished();
        });
    }

    /** Ends the dictation if its field is gone, or has lost the words it held. */
    private static void check() {
        InputMethodService service = keyboard.get();
        InputConnection field = service == null ? null : service.getCurrentInputConnection();
        if (field == null || field != bound.get() || gone.emptied(empty(field))) end();
    }

    /** Asked before SwiftKey writes words it was given. False drops them. */
    public static boolean allow(Object listener, Bundle bundle) {
        try {
            if (!current(listener)) return false;
            if (!fresh) return true;
            if (!over) check();
            if (over) return false;
            ArrayList<String> words = bundle == null ? null
                    : bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            InputConnection field = bound.get();
            if (words == null || words.isEmpty() || words.get(0) == null || words.get(0).isEmpty()) {
                // Words being taken back may leave the field empty without anything having been sent.
                gone.reset();
                return true;
            }
            gone.wrote();
            int which = number;
            // SwiftKey writes during this call or just after it.
            MAIN.post(() -> {
                try {
                    if (which == number && field != null) gone.looked(empty(field));
                } catch (RuntimeException failure) {
                    Failures.log(failure);
                }
            });
            return true;
        } catch (RuntimeException failure) {
            Failures.log(failure);
            return true;
        }
    }

    /** For the closing results: SwiftKey still clears up, but with no words when they must not be written. */
    public static void closing(Object listener, Bundle bundle) {
        if (!allow(listener, bundle) && bundle != null) bundle.remove(SpeechRecognizer.RESULTS_RECOGNITION);
    }

    /** True if the recognizer was asked to finish; false leaves the stop to SwiftKey's own mic. */
    public static boolean finish() {
        try {
            SpeechRecognizer current = recognizer.get();
            if (!fresh || over || current == null) return false;
            current.stopListening();
            return true;
        } catch (RuntimeException failure) {
            Failures.log(failure);
            return false;
        }
    }

    /** True only when the field can be read and holds nothing at all. */
    private static boolean empty(InputConnection field) {
        CharSequence before = field.getTextBeforeCursor(1, 0), after = field.getTextAfterCursor(1, 0);
        CharSequence selected = field.getSelectedText(0);
        return before != null && after != null && before.length() == 0 && after.length() == 0
                && (selected == null || selected.length() == 0);
    }
}
