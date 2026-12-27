package app.mtndalepatches.extension.swiftkey;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.text.TextUtils;

import app.mtndalepatches.extension.settings.Failures;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Names from SwiftKey's learned words, sent with each dictation so the voice helper can spell them. Kept on the
 * phone: copied when SwiftKey saves what it learned, and given only to the helper.
 */
public final class VoiceNames {
    private VoiceNames() {}

    private static final String FILE = "mtndale_voice_names";
    private static final int MOST = 150;

    // Filled in by the patch with SwiftKey's own names.
    private static String engineFieldName() { return ""; }
    private static String readyName() { return ""; }
    private static String sessionFieldName() { return ""; }

    /** When the words were last copied. Only the engine's thread touches it. */
    private static long copied = -30_000;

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
            Object session = engine.getClass().getField(sessionFieldName()).get(engine);
            Object trainer = session.getClass().getMethod("getTrainer").invoke(session);
            ClassLoader loader = engine.getClass().getClassLoader();
            Class<?> type = loader.loadClass("com.microsoft.fluency.Trainer");
            Method term = loader.loadClass("com.microsoft.fluency.Term").getMethod("getTerm");
            Set<String> names = new LinkedHashSet<>();
            Map<?, ?> counts = (Map<?, ?>) type.getMethod("getTermCounts").invoke(trainer);
            Set<String> learned = new HashSet<>();
            for (Object key : counts.keySet()) learned.add((String) term.invoke(key));
            // Words of the user's own first, then the other capitalised words they type; most used first.
            for (String source : new String[]{"getNovelTerms", "getTermCounts"}) {
                List<Map.Entry<?, ?>> words = new ArrayList<>(
                        ((Map<?, ?>) type.getMethod(source).invoke(trainer)).entrySet());
                Collections.sort(words, (a, b) -> Long.compare(
                        ((Number) b.getValue()).longValue(), ((Number) a.getValue()).longValue()));
                for (Map.Entry<?, ?> word : words) {
                    if (names.size() >= MOST) break;
                    String text = (String) term.invoke(word.getKey());
                    // One also typed without its capital is an ordinary word at the start of a sentence.
                    if (isName(text) && !learned.contains(text.toLowerCase(Locale.ROOT))) names.add(text);
                }
            }
            SharedPreferences saved = saved();
            if (saved == null) return;
            String all = TextUtils.join("\n", names);
            if (!all.equals(saved.getString("names", ""))) saved.edit().putString("names", all).apply();
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Failures.log(failure);
        }
    }

    /** A capitalised word that is not all capitals. */
    static boolean isName(String word) {
        return word != null && word.length() >= 3 && word.length() <= 30
                && Character.isUpperCase(word.charAt(0)) && !word.equals(word.toUpperCase(Locale.ROOT));
    }

    /** Called just before SwiftKey starts listening. */
    public static void add(Intent intent) {
        try {
            SharedPreferences saved = saved();
            String all = saved == null ? "" : saved.getString("names", "");
            if (!all.isEmpty()) {
                intent.putStringArrayListExtra("app.mtndale.names", new ArrayList<>(Arrays.asList(all.split("\n"))));
            }
        } catch (RuntimeException failure) {
            Failures.log(failure);
        }
    }

    /** The app's own private settings file; neither caller has a context at hand. */
    private static SharedPreferences saved() {
        try {
            Application app = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            return app == null ? null : app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        } catch (ReflectiveOperationException missing) {
            Failures.log(missing);
            return null;
        }
    }
}
