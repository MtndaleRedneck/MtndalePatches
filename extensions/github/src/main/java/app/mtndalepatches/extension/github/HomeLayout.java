package app.mtndalepatches.extension.github;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import app.fakh.extension.shared.Features;
import app.fakh.extension.shared.RowDrag;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Home page layout: reorders and hides the sections of Home, leaves out empty ones, and adds the edit button and
 * editor. The class names it reads (nrl, orl, yql, zql) belong to the one GitHub version the patch supports.
 */
public final class HomeLayout {
    private static final String ORDER = "mtndale_home_order";
    static final String HIDDEN = "mtndale_home_hidden";
    private static final String EMPTY = "mtndale_home_empty";
    private static final List<String> SECTIONS = Arrays.asList("MY_WORK", "FAVORITES", "SHORTCUTS", "RECENT");
    private static final String TAG = "mtndale_home_layout";
    /** The settings Home was last built with, so a change made elsewhere rebuilds it. */
    private static volatile String applied;

    private HomeLayout() {}

    /** Called with the finished list of Home rows. Returns it unchanged when the switch is off. */
    public static List<Object> apply(List<Object> rows) {
        SharedPreferences store = LocalOptions.preferences();
        if (store == null) return rows;
        applied = signature(store);
        if (!LocalOptions.homeLayout()) return rows;
        try {
            return arrange(store, rows);
        } catch (RuntimeException | ReflectiveOperationException unexpected) {
            android.util.Log.w("MtndalePatches", "Home layout", unexpected);
            return rows;
        }
    }

    private static List<Object> arrange(SharedPreferences store, List<Object> rows) throws ReflectiveOperationException {
        List<Object> banners = new ArrayList<>();
        List<Object> dividers = new ArrayList<>();
        Map<String, List<Object>> sections = new LinkedHashMap<>();
        List<String> empty = new ArrayList<>();
        List<Object> current = null;
        String name = null;
        for (Object row : rows) {
            String type = row.getClass().getName();
            if (type.equals(dividerRowName())) {
                dividers.add(row);
                current = null;
                continue;
            }
            if (type.equals(headerRowName())) {
                name = section(row);
                current = sections.get(name);
                if (current == null) sections.put(name, current = new ArrayList<>());
            }
            if (current == null) banners.add(row);
            else current.add(row);
            if (type.equals(emptyFavoritesRowName()) || type.equals(emptyShortcutsRowName())) empty.add(name);
        }
        if (sections.isEmpty()) return rows;
        // My Work with every link turned off is a heading alone; Recent with nothing in it is not listed at all.
        if (sections.containsKey("MY_WORK") && sections.get("MY_WORK").size() == 1) empty.add("MY_WORK");
        if (!sections.containsKey("RECENT")) empty.add("RECENT");
        store.edit().putString(EMPTY, String.join(",", empty)).apply();

        List<Object> result = new ArrayList<>(banners);
        List<String> hidden = hidden(store);
        int used = 0;
        boolean first = true;
        for (String section : order(store)) {
            List<Object> content = sections.get(section);
            if (content == null || hidden.contains(section) || empty.contains(section)) continue;
            if (!first && used < dividers.size()) result.add(dividers.get(used++));
            result.addAll(content);
            first = false;
        }
        return result;
    }

    // The patch writes the app's scrambled names into these.
    private static String dividerRowName() { return ""; }
    private static String headerRowName() { return ""; }
    private static String emptyFavoritesRowName() { return ""; }
    private static String emptyShortcutsRowName() { return ""; }
    private static String favoritesPickerName() { return ""; }
    private static String shortcutsPickerName() { return ""; }
    private static String navClassName() { return ""; }
    private static String navFindName() { return ""; }
    private static String navigateClassName() { return ""; }
    private static String navigateName() { return ""; }

    private static String section(Object header) throws ReflectiveOperationException {
        for (Field field : header.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
            field.setAccessible(true);
            Object value = field.get(header);
            if (value instanceof Enum) return ((Enum<?>) value).name();
        }
        throw new NoSuchFieldException("section");
    }

    private static List<String> order(SharedPreferences store) {
        List<String> order = new ArrayList<>();
        for (String name : store.getString(ORDER, "").split(",")) {
            if (SECTIONS.contains(name) && !order.contains(name)) order.add(name);
        }
        for (String name : SECTIONS) if (!order.contains(name)) order.add(name);
        return order;
    }

    /** The hidden sections. Someone who had Favorites and Shortcuts hidden before keeps them hidden. */
    private static List<String> hidden(SharedPreferences store) {
        String saved = store.getString(HIDDEN, null);
        if (saved == null) saved = store.getBoolean(LocalOptions.HIDE_HOME, false) ? "FAVORITES,SHORTCUTS" : "";
        return new ArrayList<>(Arrays.asList(saved.split(",")));
    }

    private static String signature(SharedPreferences store) {
        return LocalOptions.homeLayout() + "|" + order(store) + "|" + hidden(store);
    }

    /** Called when Home's view is created: puts the edit button on the top bar. */
    public static void attach(Object fragment, View root) {
        try {
            View bar = find(root);
            if (bar == null || !(bar.getParent() instanceof ViewGroup)) return;
            ViewGroup parent = (ViewGroup) bar.getParent();
            if (TAG.equals(parent.getTag())) return;
            Context context = bar.getContext();
            float density = context.getResources().getDisplayMetrics().density;
            FrameLayout holder = new FrameLayout(context);
            holder.setTag(TAG);
            int index = parent.indexOfChild(bar);
            ViewGroup.LayoutParams params = bar.getLayoutParams();
            holder.setId(bar.getId());
            parent.removeViewAt(index);
            holder.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            parent.addView(holder, index, params);
            View edit = new View(context);
            edit.setBackground(new Pencil(density));
            edit.setContentDescription("Home page layout");
            edit.setOnClickListener(v -> edit(fragment, v.getContext()));
            FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(Math.round(48 * density),
                    Math.round(48 * density), Gravity.BOTTOM | Gravity.END);
            // Left of the app's search, create and avatar buttons.
            corner.setMarginEnd(Math.round(228 * density));
            corner.bottomMargin = Math.round(8 * density);
            holder.addView(edit, corner);
            edit.setElevation(8 * density);
            edit.setOutlineProvider(null);
            edit.setVisibility(editButton());
            holder.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
                if (!focused) return;
                edit.setVisibility(editButton());
                SharedPreferences store = LocalOptions.preferences();
                Activity activity = activity(holder.getContext());
                if (holder.isAttachedToWindow() && store != null && activity != null && applied != null
                        && !applied.equals(signature(store))) {
                    applied = null;
                    activity.recreate();
                }
            });
        } catch (RuntimeException unexpected) {
            android.util.Log.w("MtndalePatches", "Home layout button", unexpected);
        }
    }

    /** A username or name header fills the bar up to the app's buttons, so the edit button would sit on top of it. */
    private static int editButton() {
        return LocalOptions.homeLayout() && app.fakh.extension.github.HomeHeaderText.readsHome() ? View.VISIBLE : View.GONE;
    }

    private static View find(View view) {
        if (view.getClass().getName().endsWith(".ComposeView")) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = find(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Activity activity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    private static final class Pencil extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;

        Pencil(float density) {
            this.density = density;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * density);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(0xFF0969DA);
        }

        @Override public void draw(Canvas canvas) {
            canvas.save();
            canvas.translate(getBounds().exactCenterX() - 12 * density, getBounds().exactCenterY() - 12 * density);
            canvas.scale(density, density);
            paint.setStrokeWidth(2);
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(4, 20);
            path.lineTo(8, 20);
            path.lineTo(19, 9);
            path.lineTo(15, 5);
            path.lineTo(4, 16);
            path.close();
            path.moveTo(13.5f, 6.5f);
            path.lineTo(17.5f, 10.5f);
            canvas.drawPath(path, paint);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** The editor opened from the Mtndale Patches screen, where there is no Home to open GitHub's pickers from. */
    static void editFromSettings(Context context) {
        edit(null, context);
    }

    private static void edit(Object fragment, Context context) {
        SharedPreferences store = LocalOptions.preferences();
        Activity activity = activity(context);
        if (store == null || activity == null) return;
        boolean dark = LocalOptions.darkMode(activity);
        Dialog dialog = new Dialog(activity, dark ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
        new Editor(activity, dialog, store, fragment, dark).draw();
        dialog.setOnDismissListener(ignored -> {
            // From the settings screen Home rebuilds itself when it is back in front.
            if (fragment != null && applied != null && !applied.equals(signature(store))) {
                applied = null;
                activity.recreate();
            }
        });
        dialog.show();
    }

    private static final class Editor {
        private final Activity activity;
        private final Dialog dialog;
        private final SharedPreferences store;
        private final Object fragment;
        private final int surface, ink, secondary, line;
        private final float density;

        Editor(Activity activity, Dialog dialog, SharedPreferences store, Object fragment, boolean dark) {
            this.activity = activity;
            this.dialog = dialog;
            this.store = store;
            this.fragment = fragment;
            density = activity.getResources().getDisplayMetrics().density;
            surface = dark ? (Features.on(GitHubPatchSettings.AMOLED) ? Color.BLACK : 0xFF121212) : Color.WHITE;
            ink = dark ? 0xFFF1F1F1 : 0xFF171717;
            secondary = dark ? 0xFFB9B9B9 : 0xFF5B5B5B;
            line = dark ? 0xFF393B42 : 0xFFE1E3E8;
        }

        void draw() {
            LinearLayout page = column();
            page.setBackgroundColor(surface);
            page.setFitsSystemWindows(true);
            LinearLayout bar = new LinearLayout(activity);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(dp(16), 0, dp(4), 0);
            TextView title = text("Home page layout", 20, ink);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            TextView done = text("Done", 15, 0xFF0969DA);
            done.setTypeface(Typeface.DEFAULT_BOLD);
            done.setGravity(Gravity.CENTER);
            done.setMinWidth(dp(64));
            done.setOnClickListener(v -> dialog.dismiss());
            bar.addView(done, new LinearLayout.LayoutParams(-2, dp(48)));
            page.addView(bar, new LinearLayout.LayoutParams(-1, dp(56)));

            LinearLayout body = column();
            body.setPadding(dp(14), dp(8), dp(14), dp(16));
            LinearLayout shown = column();
            List<String> hidden = hidden(store);
            List<String> empty = Arrays.asList(store.getString(EMPTY, "").split(","));
            for (String name : order(store)) {
                if (!hidden.contains(name)) shown.addView(row(shown, name, false, empty.contains(name)));
            }
            body.addView(shown);
            boolean labelled = false;
            for (String name : order(store)) {
                if (!hidden.contains(name)) continue;
                if (!labelled) {
                    TextView label = text("Hidden", 12, 0xFF0969DA);
                    label.setTypeface(Typeface.DEFAULT_BOLD);
                    label.setPadding(dp(8), dp(12), 0, dp(8));
                    body.addView(label);
                    labelled = true;
                }
                body.addView(row(shown, name, true, empty.contains(name)));
            }
            ScrollView scroll = new ScrollView(activity);
            scroll.addView(body);
            page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            dialog.setContentView(page);
        }

        private View row(LinearLayout shown, String name, boolean isHidden, boolean isEmpty) {
            String label = name.equals("MY_WORK") ? "My Work" : name.equals("FAVORITES") ? "Favorites"
                    : name.equals("SHORTCUTS") ? "Shortcuts" : "Recent";
            LinearLayout row = new LinearLayout(activity);
            row.setTag(name);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(62));
            GradientDrawable card = new GradientDrawable();
            card.setColor(surface);
            card.setCornerRadius(dp(12));
            card.setStroke(dp(1), line);
            row.setBackground(card);
            TextView button = text(isHidden ? "+" : "\u2212", 26, isHidden ? 0xFF0969DA : 0xFFCF222E);
            button.setGravity(Gravity.CENTER);
            button.setContentDescription((isHidden ? "Show " : "Hide ") + label);
            button.setOnClickListener(v -> {
                save(shown);
                List<String> hidden = hidden(store);
                if (isHidden) hidden.remove(name);
                else hidden.add(name);
                // The saved list now says what is hidden, so the old hide switch is retired.
                store.edit().putString(HIDDEN, String.join(",", hidden))
                        .putBoolean(LocalOptions.HOME_LAYOUT, true).remove(LocalOptions.HIDE_HOME).apply();
                draw();
            });
            row.addView(button, new LinearLayout.LayoutParams(dp(48), dp(62)));
            LinearLayout names = column();
            names.addView(text(label, 17, ink));
            if (isEmpty) names.addView(text("Empty", 12, secondary));
            row.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
            // Recent is filled by GitHub from your activity, so it has no picker.
            if (fragment != null && isEmpty && !isHidden && !name.equals("RECENT")) row.setOnClickListener(v -> {
                dialog.dismiss();
                pick(name);
            });
            if (!isHidden) {
                TextView handle = text("\u2261", 24, secondary);
                handle.setGravity(Gravity.CENTER);
                handle.setContentDescription("Move " + label);
                handle.setOnTouchListener(new RowDrag(shown, row, surface, 0, () -> save(shown)));
                row.addView(handle, new LinearLayout.LayoutParams(dp(48), dp(62)));
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = dp(8);
            row.setLayoutParams(params);
            return row;
        }

        /** Keeps the order of the shown rows, with the hidden ones after them. */
        private void save(LinearLayout shown) {
            List<String> order = new ArrayList<>();
            for (int i = 0; i < shown.getChildCount(); i++) order.add((String) shown.getChildAt(i).getTag());
            for (String name : order(store)) if (!order.contains(name)) order.add(name);
            store.edit().putString(ORDER, String.join(",", order)).apply();
        }

        /** Opens GitHub's own screen for choosing what a section lists. */
        private void pick(String name) {
            try {
                if (name.equals("FAVORITES")) {
                    fragment.getClass().getMethod(favoritesPickerName()).invoke(fragment);
                } else if (name.equals("SHORTCUTS")) {
                    fragment.getClass().getMethod(shortcutsPickerName()).invoke(fragment);
                } else {
                    Object navigator = call(navClassName(), navFindName(), 1, fragment);
                    Class<?> route = Class.forName("com.github.android.home.navigation.EditMyWorkRoute", false,
                            fragment.getClass().getClassLoader());
                    call(navigateClassName(), navigateName(), 4, navigator, route.getField("INSTANCE").get(null), null, 6);
                }
            } catch (ReflectiveOperationException | RuntimeException unexpected) {
                android.util.Log.w("MtndalePatches", "Home layout picker", unexpected);
            }
        }

        private Object call(String type, String method, int count, Object... arguments)
                throws ReflectiveOperationException {
            Class<?> owner = Class.forName(type, false, fragment.getClass().getClassLoader());
            next:
            for (Method candidate : owner.getDeclaredMethods()) {
                Class<?>[] types = candidate.getParameterTypes();
                if (!candidate.getName().equals(method) || types.length != count
                        || !Modifier.isStatic(candidate.getModifiers())) continue;
                for (int i = 0; i < count; i++) {
                    if (types[i] == int.class ? !(arguments[i] instanceof Integer)
                            : arguments[i] != null && !types[i].isInstance(arguments[i])) continue next;
                }
                candidate.setAccessible(true);
                return candidate.invoke(null, arguments);
            }
            throw new NoSuchMethodException(type + "." + method);
        }

        private LinearLayout column() {
            LinearLayout box = new LinearLayout(activity);
            box.setOrientation(LinearLayout.VERTICAL);
            return box;
        }

        private TextView text(String value, int size, int color) {
            TextView view = new TextView(activity);
            view.setText(value);
            view.setTextSize(size);
            view.setTextColor(color);
            return view;
        }

        private int dp(int value) { return Math.round(density * value); }
    }
}
