package app.mtndalepatches.extension.swiftkey;

import app.mtndalepatches.extension.settings.Failures;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which buttons sit on the toolbar. SwiftKey fills it to the screen's width, so a button that leaves it pulls the
 * next one up. Here the bar holds the buttons the user left on it, and no others.
 */
public final class ToolbarCount {
    private ToolbarCount() {}

    private static final String COUNT = "toolbar_count";
    private static final String IDS = "toolbar_ids";
    /** Set by a drag, until the toolbar is next built and the buttons on it are written down. */
    private static final String DRAGGED = "toolbar_dragged";

    /** The most buttons that fit, as SwiftKey last worked it out. */
    private static int fits = Integer.MAX_VALUE;

    /**
     * Puts the user's buttons first and says how many of the list go on the bar. A button that is switched off
     * keeps its place for when it returns, and nothing takes it meanwhile.
     *
     * @param items the buttons SwiftKey may show, in order. The first {@code stock} of them would fill the bar.
     */
    public static int shown(List<Object> items, int stock) {
        fits = stock;
        Context context = context();
        if (context == null) return stock;
        SharedPreferences preferences = PatchPreferences.get(context);
        int count = preferences.getInt(COUNT, -1);
        if (count < 0) return stock;
        try {
            List<String> ids = new ArrayList<>(items.size());
            for (Object item : items) ids.add(id(item));
            Set<String> onBar = new LinkedHashSet<>();
            String saved = preferences.getString(IDS, null);
            if (saved == null || preferences.getBoolean(DRAGGED, false)) {
                onBar.addAll(ids.subList(0, Math.min(count, Math.min(stock, ids.size()))));
                if (saved != null) {
                    for (String id : saved.split(",")) {
                        if (!ids.contains(id)) onBar.add(id);
                    }
                }
                preferences.edit().putString(IDS, TextUtils.join(",", onBar)).putBoolean(DRAGGED, false).apply();
            } else {
                onBar.addAll(Arrays.asList(saved.split(",")));
            }
            List<Object> first = new ArrayList<>();
            List<Object> rest = new ArrayList<>();
            for (int i = 0; i < ids.size(); i++) (onBar.contains(ids.get(i)) ? first : rest).add(items.get(i));
            items.clear();
            items.addAll(first);
            items.addAll(rest);
            return Math.min(first.size(), stock);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            Failures.log(unavailable);
            return stock;
        }
    }

    private static String id(Object item) throws ReflectiveOperationException {
        Method method = item.getClass().getMethod("getItemId");
        method.setAccessible(true);
        return String.valueOf(method.invoke(item));
    }

    /** The reorder screen's grid, as last picked up from. */
    private static WeakReference<View> grid = new WeakReference<>(null);

    /** A button on the reorder screen is about to be picked up. */
    public static void picking(View view) {
        grid = new WeakReference<>(view);
    }

    /**
     * Android's own buzz for picking something up, which pays no heed to SwiftKey's vibration switch. SwiftKey
     * buzzes a button picked up on the reorder screen itself, under that switch, so there Android's is left out.
     */
    public static void pickedUp(View item, int buzz) {
        View reorder = grid.get();
        if (reorder == null || item.getParent() != reorder) item.performHapticFeedback(buzz);
    }

    /**
     * One step of dragging on the reorder screen, where the items before the divider are the bar.
     *
     * @return the divider's place afterwards.
     */
    public static int move(List<Object> items, int from, int to, int divider) {
        // Each step of the drag moves a button, so each one vibrates.
        View shown = grid.get();
        if (from != to && shown != null) ClipboardShortcuts.vibrateLikeAKey(shown);
        int after = divider;
        if (from < divider && to >= divider) after--;
        else if (from > divider && to <= divider) after++;
        // A full bar, or its last button: the divider stays put and another button takes the place.
        if (after > fits || after < 1) {
            Object line = items.remove(divider);
            Object item = items.remove(from > divider ? from - 1 : from);
            items.add(to > divider ? to - 1 : to, item);
            items.add(divider, line);
            after = divider;
        } else {
            items.add(to, items.remove(from));
        }
        Context context = context();
        if (context != null) {
            PatchPreferences.get(context).edit().putInt(COUNT, after).putBoolean(DRAGGED, true).apply();
        }
        return after;
    }

    /**
     * The reorder screen's grid is divided once, when it opens. This number divides evenly by any count of buttons
     * on the bar, so the bar can gain or lose one while the screen is open.
     */
    private static final int SPANS = 27720;

    private static int columns = 4;

    public static void columns(int gridColumns) {
        columns = gridColumns;
    }

    public static int spans(int stock) {
        return SPANS;
    }

    /** The width of one cell: a button on the bar, the divider below it, or a button in the grid. */
    public static int span(int position, int onBar) {
        // A cell is as tall as it is wide, so a short bar keeps the grid's cell size.
        if (position < onBar) return SPANS / Math.max(onBar, columns);
        return position == onBar ? SPANS : SPANS / columns;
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
}
