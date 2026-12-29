package app.mtndalepatches.extension.swiftkey;

import app.mtndalepatches.extension.settings.Failures;
import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.util.Log;
import android.view.inputmethod.InputConnection;

import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Two buttons of SwiftKey's own toolbar. SwiftKey draws, colors and reorders them like its other buttons.
 * The toolbar's item interface has renamed methods, so they are told apart by what they take and return, and the
 * press by the name the patch reads from SwiftKey.
 */
public final class UndoRedo {
    private UndoRedo() {}

    private static final int UNDO = 0x4d540001;
    private static final int REDO = 0x4d540002;

    private static volatile WeakReference<InputMethodService> keyboard = new WeakReference<>(null);

    // Filled in by the patch with SwiftKey's own name for the press method.
    private static String pressName() { return ""; }

    public static void keyboardStarted(InputMethodService started) {
        keyboard = new WeakReference<>(started);
    }

    /** SwiftKey's list of toolbar button ids, which is also its default order, with ours in front. */
    public static List<Integer> ids(List<Integer> stock) {
        List<Integer> all = new ArrayList<>(stock.size() + 2);
        all.add(UNDO);
        all.add(REDO);
        all.addAll(stock);
        return Collections.unmodifiableList(all);
    }

    /** An order saved before these buttons existed gets them in front. Once saved, the user's order stands. */
    public static List<Integer> order(List<Integer> saved) {
        if (saved.isEmpty() || saved.contains(UNDO) || !on()) return saved;
        return ids(saved);
    }

    /** Takes the buttons out of those the toolbar may show while the switch is off. */
    static void filter(List<?> allowed) {
        if (on()) return;
        allowed.remove(Integer.valueOf(UNDO));
        allowed.remove(Integer.valueOf(REDO));
    }

    private static boolean on() {
        Context context = context();
        return context != null && PatchPreferences.enabled(context, PatchPreferences.UNDO_REDO);
    }

    private static Context context() {
        try {
            return (Context) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            Failures.log(unavailable);
            return null;
        }
    }

    /** The button for one of our ids, or null for SwiftKey's own. */
    public static Object item(Object id, Class<?> type) {
        if (!(id instanceof Integer)) return null;
        int value = (Integer) id;
        if (value != UNDO && value != REDO) return null;
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, new Button(value));
    }

    private static final class Button implements InvocationHandler {
        private final int id;

        Button(int id) { this.id = id; }

        @Override public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            Class<?> result = method.getReturnType();
            boolean bare = args == null;
            if (name.equals("hashCode") && bare) return id;
            if (name.equals("equals") && !bare) return proxy == args[0];
            if (name.equals("toString") && bare) return label();
            if (result == int.class) return name.equals("getItemId") ? id : icon();
            // Without arguments: shown and enabled. With one: whether a long press was used.
            if (result == boolean.class) return bare;
            if (result == String.class) return label();
            if (result == void.class) {
                if (name.equals(pressName())) act();
                return null;
            }
            if (result.isEnum()) return kind(result);
            if (List.class.isAssignableFrom(result) || result == java.util.Collection.class) {
                return Collections.emptyList();
            }
            return null;
        }

        private String label() { return id == UNDO ? "Undo" : "Redo"; }

        private int icon() {
            Context context = context();
            if (context == null) return 0;
            String name = id == UNDO ? "mtndale_undo" : "mtndale_redo";
            int icon = context.getResources().getIdentifier(name, "drawable", context.getPackageName());
            // A clone's resources keep SwiftKey's own package name.
            return icon != 0 ? icon : context.getResources().getIdentifier(name, "drawable", "com.touchtype.swiftkey");
        }

        /** SwiftKey's usage category for the button. It only names the press. */
        private static Object kind(Class<?> type) {
            for (Object value : type.getEnumConstants()) {
                if (((Enum<?>) value).name().equals("CUSTOMIZER")) return value;
            }
            return type.getEnumConstants()[0];
        }

        private void act() {
            InputMethodService service = keyboard.get();
            if (service == null) return;
            InputConnection field = service.getCurrentInputConnection();
            if (field == null) {
                Log.w("Mtndale", "No field to " + label());
                return;
            }
            field.performContextMenuAction(id == UNDO ? android.R.id.undo : android.R.id.redo);
        }
    }
}
