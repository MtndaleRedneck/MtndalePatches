package app.mtndalepatches.extension.swiftkey;

import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.DialogInterface;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Puts a word into SwiftKey's learned words, through the same call SwiftKey makes when it learns on its own.
 * A word removed earlier is taken off the block lists first, or it would stay hidden.
 */
public final class SaveWord {
    private SaveWord() {}

    /** The word of the popup being opened, or null when it stays as SwiftKey draws it. */
    private static String word;
    private static Object learner;
    private static DialogInterface.OnClickListener remove;
    private static DialogInterface.OnClickListener cancel;

    // SwiftKey's own names are scrambled and change with every update, so the patch finds each one and fills it in.
    private static String holderFieldName() { return ""; }
    private static String modeFieldName() { return ""; }
    private static String stateFieldName() { return ""; }
    private static String preferencesFieldName() { return ""; }
    private static String consentName() { return ""; }
    private static String serviceFieldName() { return ""; }
    private static String taskClassName() { return ""; }
    private static String wrapperClassName() { return ""; }
    private static String wrapperFieldName() { return ""; }
    private static String queuedClassName() { return ""; }
    private static String submitName() { return ""; }
    private static String engineFieldName() { return ""; }
    private static String readyName() { return ""; }
    private static String sessionFieldName() { return ""; }
    private static String writeName() { return ""; }
    private static String handlerFieldName() { return ""; }
    private static String storeFieldName() { return ""; }
    private static String foldersFieldName() { return ""; }
    private static String directoryName() { return ""; }

    /** A held suggestion is about to open SwiftKey's "Remove prediction?" popup. */
    public static void opening(Context context, Object candidate, Object controller) {
        word = null;
        remove = null;
        cancel = null;
        try {
            if (!PatchPreferences.get(context).getBoolean(PatchPreferences.SAVE_WORD, false)) return;
            if (privateField(context)) return;
            Object holder = controller.getClass().getField(holderFieldName()).get(controller);
            if (incognito(holder)) return;
            Method text = candidate.getClass().getMethod("getCorrectionSpanReplacementText");
            text.setAccessible(true);
            String held = (String) text.invoke(candidate);
            // One word only: that is also all SwiftKey's own Remove takes.
            if (held == null || held.indexOf(' ') >= 0 || held.codePoints().noneMatch(Character::isLetter)) return;
            learner = holder;
            word = held;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Log.w("Mtndale", "Save word unavailable", failure);
        }
    }

    /** SwiftKey's own action for the popup's OK: removing the word. */
    public static void removeAction(Object listener) {
        remove = (DialogInterface.OnClickListener) listener;
    }

    public static void cancelAction(Object listener) {
        cancel = (DialogInterface.OnClickListener) listener;
    }

    /** The popup is about to show: the word as its title, with Save, Remove and Cancel. */
    public static void opened(Dialog dialog) {
        final String held = word;
        final Object holder = learner;
        final DialogInterface.OnClickListener removal = remove;
        final DialogInterface.OnClickListener dismissal = cancel;
        word = null;
        learner = null;
        remove = null;
        cancel = null;
        if (held == null || removal == null) return;
        try {
            // SwiftKey has not shown the popup yet, so its title and buttons do not exist until this.
            dialog.create();
            Button save = dialog.findViewById(android.R.id.button1);
            Button second = dialog.findViewById(android.R.id.button2);
            Button third = dialog.findViewById(android.R.id.button3);
            if (save == null || second == null || third == null) return;
            Resources resources = dialog.getContext().getResources();
            int titleId = id(resources, dialog, "alertTitle");
            TextView title = dialog.findViewById(titleId);
            if (title == null) return;
            title.setText("\u201c" + held + "\u201d");
            title.setTypeface(title.getTypeface(), Typeface.BOLD);
            // Without the message, its panel and the gap under the title would be left empty.
            for (String name : new String[]{"contentPanel", "titleDividerNoCustom"}) {
                View unused = dialog.findViewById(id(resources, dialog, name));
                if (unused != null) unused.setVisibility(View.GONE);
            }
            button(save, "Save", dialog, () -> save(holder, held));
            button(second, "Remove", dialog, () -> removal.onClick(dialog, DialogInterface.BUTTON_POSITIVE));
            button(third, "Cancel", dialog, () -> {
                if (dismissal != null) dismissal.onClick(dialog, DialogInterface.BUTTON_NEGATIVE);
            });
            stack(save, second, third);
        } catch (RuntimeException failure) {
            Log.w("Mtndale", "Save word popup left as SwiftKey drew it", failure);
        }
    }

    private static int id(Resources resources, Dialog dialog, String name) {
        int id = resources.getIdentifier(name, "id", dialog.getContext().getPackageName());
        // A clone's resources keep SwiftKey's own package name.
        return id != 0 ? id : resources.getIdentifier(name, "id", "com.touchtype.swiftkey");
    }

    /** One button per line: Save, Remove, Cancel. They go into their own column, out of reach of the row's sizing. */
    private static void stack(Button... buttons) {
        ViewGroup row = (ViewGroup) buttons[0].getParent();
        LinearLayout column = new LinearLayout(row.getContext());
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.END);
        for (Button button : buttons) {
            ViewGroup.LayoutParams size = button.getLayoutParams();
            ((ViewGroup) button.getParent()).removeView(button);
            column.addView(button, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, size.height));
        }
        row.removeAllViews();
        row.addView(column, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static void button(Button button, String label, Dialog dialog, Runnable action) {
        button.setText(label);
        button.setVisibility(View.VISIBLE);
        button.setOnClickListener(view -> {
            ClipboardShortcuts.vibrateLikeAKey(view);
            action.run();
            dialog.dismiss();
        });
    }

    /**
     * The two cases where SwiftKey itself learns nothing: its Incognito mode, in any state but off, and a consent
     * change still waiting. A state that cannot be read throws, and nothing is saved.
     */
    private static boolean incognito(Object holder) throws ReflectiveOperationException {
        Object mode = holder.getClass().getField(modeFieldName()).get(holder);
        Object state = mode.getClass().getField(stateFieldName()).get(mode);
        if (!"INCOGNITO_OFF".equals(((Enum<?>) state).name())) return true;
        Object preferences = holder.getClass().getField(preferencesFieldName()).get(holder);
        return (Boolean) preferences.getClass().getMethod(consentName()).invoke(preferences);
    }

    /** A password field, or one that asks the keyboard not to learn. */
    private static boolean privateField(Context context) {
        while (!(context instanceof InputMethodService) && context instanceof ContextWrapper) {
            context = ((ContextWrapper) context).getBaseContext();
        }
        // A field that cannot be looked at counts as private.
        if (!(context instanceof InputMethodService)) return true;
        EditorInfo field = ((InputMethodService) context).getCurrentInputEditorInfo();
        if (field == null) return true;
        if ((field.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return true;
        int kind = field.inputType & (InputType.TYPE_MASK_CLASS | InputType.TYPE_MASK_VARIATION);
        return kind == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
                || kind == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                || kind == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
                || kind == (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    }

    /**
     * @param learner SwiftKey's holder of the engine service and the preferences.
     * @param word    One word, as shown in the suggestion bar.
     */
    public static void save(Object learner, String word) {
        if (word == null || word.isEmpty() || word.indexOf(' ') >= 0) return;
        try {
            // Incognito: SwiftKey learns nothing there, and neither does this.
            if (incognito(learner)) return;
            Object service = learner.getClass().getField(serviceFieldName()).get(learner);
            ClassLoader loader = service.getClass().getClassLoader();
            Class<?> taskClass = loader.loadClass(taskClassName());
            Object task = Proxy.newProxyInstance(loader, new Class<?>[]{taskClass}, (proxy, method, args) -> {
                if (args == null || args.length != 1) {
                    if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                    return "SaveWord";
                }
                if ("equals".equals(method.getName())) return proxy == args[0];
                try {
                    learn(loader, args[0], word);
                } catch (Exception failure) {
                    Log.w("Mtndale", "Word not saved", failure);
                }
                return null;
            });
            Class<?> wrapperClass = loader.loadClass(wrapperClassName());
            // The app merged this class's constructor away, so the object is made without one.
            Field unsafeField = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            Object unsafe = unsafeField.get(null);
            Object wrapper = unsafe.getClass().getMethod("allocateInstance", Class.class)
                    .invoke(unsafe, wrapperClass);
            wrapperClass.getField(wrapperFieldName()).set(wrapper, task);
            service.getClass().getMethod(submitName(), loader.loadClass(queuedClassName())).invoke(service, wrapper);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Log.w("Mtndale", "Word not saved", failure);
        }
    }

    private static void learn(ClassLoader loader, Object context, String word) throws Exception {
        Object engine = context.getClass().getField(engineFieldName()).get(context);
        if (!(Boolean) engine.getClass().getMethod(readyName()).invoke(engine)) return;
        Object session = engine.getClass().getField(sessionFieldName()).get(engine);
        Object trainer = session.getClass().getMethod("getTrainer").invoke(session);
        trainer.getClass().getMethod("removeFromBlocklist", String.class).invoke(trainer, word);
        unlist(engine, word);
        Class<?> sequenceClass = loader.loadClass("com.microsoft.fluency.Sequence");
        Class<?> termClass = loader.loadClass("com.microsoft.fluency.Term");
        Object sequence = sequenceClass.getConstructor().newInstance();
        sequenceClass.getMethod("append", termClass)
                .invoke(sequence, termClass.getConstructor(String.class).newInstance(word));
        Object all = loader.loadClass("com.microsoft.fluency.TagSelectors").getMethod("allModels").invoke(null);
        trainer.getClass()
                .getMethod("addSequence", sequenceClass, loader.loadClass("com.microsoft.fluency.TagSelector"))
                .invoke(trainer, sequence, all);
        // Writes the learned words to storage now.
        context.getClass().getMethod(writeName()).invoke(context);
    }

    /** Takes the word off the list of removals that waits to be sent to the user's synced words. */
    private static void unlist(Object engine, String word) {
        try {
            Object handler = engine.getClass().getField(handlerFieldName()).get(engine);
            Object store = handler.getClass().getField(storeFieldName()).get(handler);
            Object folders = store.getClass().getField(foldersFieldName()).get(store);
            File list = new File((File) folders.getClass().getMethod(directoryName()).invoke(folders), "Read bl");
            if (!list.exists()) return;
            JSONObject saved = new JSONObject(new String(Files.readAllBytes(list.toPath()), StandardCharsets.UTF_8));
            JSONArray words = saved.optJSONArray("stopWords");
            if (words == null) return;
            JSONArray kept = new JSONArray();
            for (int i = 0; i < words.length(); i++) {
                if (!word.equals(words.getString(i))) kept.put(words.getString(i));
            }
            saved.put("stopWords", kept);
            Files.write(list.toPath(), saved.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception failure) {
            Log.w("Mtndale", "Removal list left as it was", failure);
        }
    }
}
