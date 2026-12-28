package app.mtndalepatches.extension.swiftkey;

import android.app.Application;
import android.content.Context;
import android.os.SystemClock;
import android.text.TextUtils;

import app.mtndalepatches.extension.settings.Failures;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The words SwiftKey has learned from the user, which the speech service listens out for. Kept on the phone: copied
 * to the app's no-backup files (left out of backup and phone transfer)
 * when SwiftKey saves what it learned, and read only by the voice service.
 */
public final class VoiceNames {
    private VoiceNames() {}

    // A new name each time what goes in changes, so a list made the old way is never read.
    private static final String FILE = "mtndale-voice-own-words";
    private static final String OLD_FILE = "mtndale-voice-words";
    /** The most used of the user's own words. A long list makes the model write words nobody said. */
    public static final int MOST = 2_000;

    // Filled in by the patch with SwiftKey's own names.
    private static String engineFieldName() { return ""; }
    private static String readyName() { return ""; }
    private static String sessionFieldName() { return ""; }

    /** When the words were last copied. The settings screen resets it; otherwise the engine's thread owns it. */
    private static volatile long copied = -30_000;

    /** Called on the engine's thread ahead of each of its tasks; copies the words at most twice a minute. */
    public static void soon(Object task) {
        if (SystemClock.elapsedRealtime() - copied >= 30_000) learned(task);
    }

    /** Called on the engine's thread, with the task's context, also as SwiftKey writes its learned words. */
    public static void learned(Object task) {
        try {
            Object engine = task.getClass().getField(engineFieldName()).get(task);
            if (!(Boolean) engine.getClass().getMethod(readyName()).invoke(engine)) return;
            // Marked before the work, so a failure is not retried ahead of every task.
            copied = SystemClock.elapsedRealtime();
            // Switched off, no copy of the learned words is kept.
            Application app = application();
            if (app == null) return;
            // The list an earlier version kept is no longer used.
            app.deleteSharedPreferences("mtndale_voice_names");
            new File(app.getNoBackupFilesDir(), OLD_FILE).delete();
            if (!VoiceRoute.on(app)) {
                forget(app);
                return;
            }
            Object session = engine.getClass().getField(sessionFieldName()).get(engine);
            Object trainer = session.getClass().getMethod("getTrainer").invoke(session);
            ClassLoader loader = engine.getClass().getClassLoader();
            Class<?> type = loader.loadClass("com.microsoft.fluency.Trainer");
            Method term = loader.loadClass("com.microsoft.fluency.Term").getMethod("getTerm");
            Set<String> words = new LinkedHashSet<>();
            // Only the user's own words, the ones SwiftKey's dictionary doesn't have, most used first. Never everything
            // they type: favouring common words makes the model invent sentences from quiet ("the bottom of the
            // bottom of the").
            List<Map.Entry<?, ?>> entries = new ArrayList<>(
                    ((Map<?, ?>) type.getMethod("getNovelTerms").invoke(trainer)).entrySet());
            Collections.sort(entries, (a, b) -> Long.compare(
                    ((Number) b.getValue()).longValue(), ((Number) a.getValue()).longValue()));
            for (Map.Entry<?, ?> entry : entries) {
                if (words.size() >= MOST) break;
                String word = (String) term.invoke(entry.getKey());
                words.add(word);
                // The decoder tells capitals apart, and SwiftKey often keeps a name in lower case.
                if (!word.isEmpty() && word.equals(word.toLowerCase(Locale.ROOT))) {
                    words.add(Character.toUpperCase(word.charAt(0)) + word.substring(1));
                }
            }
            save(TextUtils.join("\n", words));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Failures.log(failure);
        }
    }

    private static String written;

    /**
     * Replaced in one step, so the voice service's process never reads half a list. Takes the same lock as forget,
     * so a copy can't land after switching off removed it.
     */
    private static synchronized void save(String all) {
        Application app = application();
        // Asked again here: the switch may have gone off while the list was being put together.
        if (app == null || !VoiceRoute.on(app) || all.equals(written) && new File(app.getNoBackupFilesDir(), FILE).exists()) return;
        File next = new File(app.getNoBackupFilesDir(), FILE + ".new");
        try (Writer out = new OutputStreamWriter(new FileOutputStream(next), StandardCharsets.UTF_8)) {
            out.write(all);
        } catch (IOException failure) {
            Failures.log(failure);
            return;
        }
        if (next.renameTo(new File(app.getNoBackupFilesDir(), FILE))) written = all;
    }

    /** Has the next engine task copy the words straight away, for when voice typing is switched back on. */
    static void due() { copied = -30_000; }

    /** Removes the copy; SwiftKey's own learned words are untouched. */
    static synchronized void forget(Context context) {
        new File(context.getNoBackupFilesDir(), FILE).delete();
        new File(context.getNoBackupFilesDir(), OLD_FILE).delete();
        new File(context.getNoBackupFilesDir(), FILE + ".new").delete();
    }

    /** The saved words, or none if SwiftKey has not copied any yet. */
    public static List<String> read(Context context) {
        List<String> words = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                new FileInputStream(new File(context.getNoBackupFilesDir(), FILE)), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) words.add(line);
        } catch (FileNotFoundException none) {
            return words;
        } catch (IOException failure) {
            Failures.log(failure);
        }
        return words;
    }

    /** The engine's thread has no context at hand. */
    private static Application application() {
        try {
            return (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
        } catch (ReflectiveOperationException missing) {
            Failures.log(missing);
            return null;
        }
    }
}
