package app.mtndalepatches.extension.swiftkey;

import app.mtndalepatches.extension.settings.Failures;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridView;
import android.widget.ImageView;

import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One tab for guesses, locked emoji and recent emoji, in that order. Holding any emoji of the panel offers to lock it
 * to that tab, using the action button SwiftKey's own skin tone popup already has.
 */
public final class EmojiLock {
    private EmojiLock() {}

    private static final String LOCKED = "locked_emoji";
    /** SwiftKey's ids for the popup's action button and its divider. */
    private static final int ACTION = 0x7f0a0196;
    private static final int DIVIDER = 0x7f0a0197;
    /** The popup's grid of the emoji and its skin tones. */
    private static final int GRID = 0x7f0a0195;
    private static final int SUGGESTIONS = 4;

    private static Object recentsSource;
    private static Object recentsPage;
    private static Object toneModel;
    private static String held;
    /** The list handed to the popup of the held emoji: how that popup is told from any other one. */
    private static List<?> heldVariants;
    /** The emoji the popup being drawn may lock, or null when it belongs to something else. */
    private static String popupEmoji;
    private static boolean ownAction;
    /** The button being held, so that its mark is redrawn as soon as it is locked or unlocked. */
    private static WeakReference<View> heldView = new WeakReference<>(null);

    // SwiftKey's own names are scrambled and change with every update, so the patch finds each member and fills
    // its name in here.
    private static String pageFields() { return ""; }
    private static String openName() { return ""; }
    private static String closeName() { return ""; }
    private static String itemName() { return ""; }
    private static String positionName() { return ""; }
    private static String detailName() { return ""; }
    private static String toneName() { return ""; }
    private static String stateVariantsName() { return ""; }
    private static String stateActionName() { return ""; }
    private static String popupActionName() { return ""; }
    private static String recentsStoreName() { return ""; }
    private static String storeChangedName() { return ""; }
    private static String storeStateName() { return ""; }

    private static Context context() {
        try {
            return (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
        } catch (ReflectiveOperationException unavailable) {
            Failures.log(unavailable);
            return null;
        }
    }

    private static boolean on() {
        Context context = context();
        return context != null && PatchPreferences.get(context).getBoolean(PatchPreferences.COMBINED_EMOJI, false);
    }

    private static List<String> locked() {
        Context context = context();
        if (context == null) return new ArrayList<>();
        String saved = PatchPreferences.get(context).getString(LOCKED, "");
        return saved.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(saved.split("\n")));
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        return owner.getClass().getField(name).get(owner);
    }

    private static Object call(Object target, String name, Object... arguments) throws ReflectiveOperationException {
        Method found = null;
        for (Method method : target.getClass().getMethods()) {
            if (method.isBridge() || !method.getName().equals(name) || !takes(method, arguments)) continue;
            // Two methods the arguments fit: better to do nothing than to call the wrong one.
            if (found != null) throw new NoSuchMethodException("ambiguous " + name);
            found = method;
        }
        if (found == null) throw new NoSuchMethodException(name);
        found.setAccessible(true);
        return found.invoke(target, arguments);
    }

    private static boolean takes(Method method, Object[] arguments) {
        Class<?>[] types = method.getParameterTypes();
        if (types.length != arguments.length) return false;
        for (int i = 0; i < types.length; i++) {
            Class<?> type = types[i] == int.class ? Integer.class
                    : types[i] == boolean.class ? Boolean.class : types[i];
            if (arguments[i] != null && !type.isInstance(arguments[i])) return false;
        }
        return true;
    }

    /** Whether the call is that method: its name and the one kind of argument it is given, if any. */
    private static boolean asks(Method method, String name, Class<?> argument) {
        Class<?>[] types = method.getParameterTypes();
        return method.getName().equals(name) && (argument == null ? types.length == 0
                : types.length == 1 && types[0] == argument);
    }

    /** Remembers SwiftKey's preferred skin tone lookup. */
    public static void tones(Object model) {
        toneModel = model;
    }

    /** Replaces the Recent page with the combined one and drops the guesses page. */
    public static void pages(List<Object> pages) {
        recentsSource = null;
        if (!on()) return;
        try {
            // The page's fields, in the order its constructor takes them: source, behaviour, two resources,
            // tab, size.
            String[] part = pageFields().split(",");
            Object guesses = null;
            Object recents = null;
            for (Object page : pages) {
                String tab = ((Enum<?>) field(page, part[4])).name();
                if ("PREDICTIONS".equals(tab)) guesses = page;
                if ("RECENTS".equals(tab)) recents = page;
            }
            if (recents == null) return;
            Object recent = field(recents, part[0]);
            Object guess = guesses == null ? null : field(guesses, part[0]);
            Class<?>[] types = recent.getClass().getInterfaces();
            Object combined = Proxy.newProxyInstance(recent.getClass().getClassLoader(), types,
                    new Combined(recent, guess));
            Object behaviour = field(guesses == null ? recents : guesses, part[1]);
            Object page = null;
            for (java.lang.reflect.Constructor<?> constructor : recents.getClass().getConstructors()) {
                if (constructor.getParameterTypes().length != 6) continue;
                page = constructor.newInstance(combined, behaviour, field(recents, part[2]), field(recents, part[3]),
                        field(recents, part[4]), field(recents, part[5]));
            }
            if (page == null) return;
            recentsSource = field(recents, part[5]);
            recentsPage = recent;
            pages.set(pages.indexOf(recents), page);
            if (guesses != null) pages.remove(guesses);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Failures.log(failure);
        }
    }

    private static final class Combined implements InvocationHandler {
        private final Object recents;
        private final Object guesses;
        private List<String> shown;
        /** For each shown emoji, its place among the recents, or -1. */
        private List<Integer> places;

        Combined(Object recents, Object guesses) {
            this.recents = recents;
            this.guesses = guesses;
        }

        @Override
        public synchronized Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
            String called = method.getName();
            if (asks(method, openName(), null)) {
                if (guesses != null) call(guesses, called);
                call(recents, called);
                build();
                return null;
            }
            if (asks(method, closeName(), null)) {
                call(recents, called);
                shown = null;
                return null;
            }
            if (asks(method, itemName(), int.class)) {
                if (shown == null) build();
                return shown.get((Integer) arguments[0]);
            }
            if (asks(method, positionName(), String.class)) {
                if (shown == null) build();
                return shown.indexOf((String) arguments[0]);
            }
            if (asks(method, detailName(), int.class)) {
                if (shown == null) build();
                int place = places.get((Integer) arguments[0]);
                return place < 0 ? null : call(recents, called, place);
            }
            switch (called) {
                case "getCount":
                    if (shown == null) build();
                    return shown.size();
                case "equals":
                    return proxy == arguments[0];
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "toString":
                    return "CombinedEmoji";
                default:
                    return call(recents, method.getName(), arguments == null ? new Object[0] : arguments);
            }
        }

        /**
         * One flowing list: a few suggestions, then locked, then recent. Suggested and recent emoji show once
         * whatever their skin tone, while every locked tone keeps its own place.
         */
        private void build() throws ReflectiveOperationException {
            List<String> result = new ArrayList<>();
            List<Integer> from = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            Set<String> exact = new HashSet<>();
            if (guesses != null) {
                int count = (Integer) call(guesses, "getCount");
                for (int i = 0; i < count && result.size() < SUGGESTIONS; i++) {
                    String emoji = (String) call(guesses, itemName(), i);
                    if (toneModel != null) emoji = (String) call(toneModel, toneName(), 1, emoji);
                    if (!seen.add(plain(emoji))) continue;
                    exact.add(toned(emoji));
                    result.add(emoji);
                    from.add(-1);
                }
            }
            for (String emoji : locked()) {
                seen.add(plain(emoji));
                if (!exact.add(toned(emoji))) continue;
                result.add(emoji);
                from.add(-1);
            }
            int count = (Integer) call(recents, "getCount");
            for (int i = 0; i < count; i++) {
                String emoji = (String) call(recents, itemName(), i);
                if (!seen.add(plain(emoji))) continue;
                result.add(emoji);
                from.add(i);
            }
            places = from;
            shown = result;
        }
    }

    /** The emoji with its skin tone but without presentation marks, so two tones of one emoji stay apart. */
    private static String toned(String emoji) {
        return emoji.replace("\uFE0F", "");
    }

    /** The emoji without its skin tone and presentation marks, so one emoji is known in any of its forms. */
    private static String plain(String emoji) {
        return emoji.replaceAll("[\\x{1F3FB}-\\x{1F3FF}\\x{FE0F}]", "");
    }

    /**
     * Runs each time SwiftKey sets up an emoji button: marks locked emoji while the combined tab is on.
     * Only emoji can be locked: SwiftKey's text faces are buttons of another kind and keep their stock behaviour.
     */
    public static void bind(View view, Object button) {
        try {
            boolean lockable = recentsSource != null && button instanceof ImageView;
            view.setTag(ACTION, lockable);
            // Whether it is locked is read when drawn: the button's emoji can still change after this.
            // The background, because SwiftKey uses the foreground for its skin tone mark.
            if (lockable) view.setBackground(new LockMark(view, button));
            else if (view.getBackground() instanceof LockMark) view.setBackground(null);
        } catch (RuntimeException failure) {
            Failures.log(failure);
        }
    }

    private static boolean lockable(Object button) {
        try {
            return Boolean.TRUE.equals(((View) call(button, "getView")).getTag(ACTION));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Failures.log(failure);
            return false;
        }
    }

    /** SwiftKey only opens the popup for emoji with skin tones. While emoji can be locked, every emoji opens it. */
    public static Object hold(Object predicate, Object button) {
        Class<?>[] types = predicate.getClass().getInterfaces();
        return Proxy.newProxyInstance(predicate.getClass().getClassLoader(), types, (proxy, method, arguments) -> {
            if (arguments != null && arguments.length == 1 && !"equals".equals(method.getName())
                    && lockable(button)) {
                return Boolean.TRUE;
            }
            method.setAccessible(true);
            return method.invoke(predicate, arguments);
        });
    }

    /** An emoji is being held. */
    public static void held(Object button) {
        heldVariants = null;
        try {
            held = lockable(button) ? (String) call(button, "getContent") : null;
            View view = held == null ? null : (View) call(button, "getView");
            heldView = new WeakReference<>(view);
            // SwiftKey gives no vibration when an emoji is held.
            if (view != null) ClipboardShortcuts.vibrateLikeAKey(view);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Failures.log(failure);
            held = null;
        }
    }

    /** The popup needs at least the emoji itself when it has no skin tones. */
    public static List<?> variants(List<?> variants) {
        if (held == null) return variants;
        // Always a list of our own: SwiftKey may hand the same one to the suggestion bar's popup later.
        List<Object> own = new ArrayList<Object>(variants);
        if (own.isEmpty()) own.add(held);
        heldVariants = own;
        return own;
    }

    /**
     * Runs before the popup draws a state. Notes whether it is the popup of the emoji held on the panel, and
     * whether it has its own action (removing a suggested emoji), which is left alone.
     */
    public static void popupState(Object state) {
        popupEmoji = null;
        try {
            if (heldVariants != null && field(state, stateVariantsName()) == heldVariants) popupEmoji = held;
            ownAction = field(state, stateActionName()) != null;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Failures.log(failure);
            ownAction = true;
        }
    }

    /** Runs after the popup draws its state: shows the Lock or Unlock button for a held emoji. */
    public static void popup(View popup) {
        try {
            String emoji = popupEmoji;
            ImageView action = popup.findViewById(ACTION);
            GridView grid = popup.findViewById(GRID);
            if (emoji == null || ownAction) {
                restore(popup, action, grid);
                return;
            }
            if (!(action.getDrawable() instanceof Pill)) action.setTag(new Stock(popup, action, grid));
            boolean isLocked = locked().contains(emoji);
            Pill pill = new Pill(popup, isLocked);
            action.setImageDrawable(pill);
            action.setBackground(null);
            ViewGroup.LayoutParams size = action.getLayoutParams();
            size.width = pill.getIntrinsicWidth();
            action.setLayoutParams(size);
            // SwiftKey squeezes its six columns into what its button leaves. The wider button needs them sized to
            // the emoji there are, each as big as SwiftKey's button was, or smaller where the screen is narrow.
            Stock stock = (Stock) action.getTag();
            int columns = Math.max(1, Math.min(6, heldVariants.size()));
            // With room on both sides of the emoji.
            int around = pill.getIntrinsicWidth() + popup.findViewById(DIVIDER).getLayoutParams().width
                    + (int) (16 * popup.getResources().getDisplayMetrics().density);
            View host = (View) popup.getParent();
            int screen = host != null && host.getWidth() > 0
                    ? host.getWidth() : popup.getResources().getDisplayMetrics().widthPixels;
            int cell = Math.min(stock.width, (screen - around) / columns);
            grid.setNumColumns(columns);
            width(grid, columns * cell);
            // The card was sized for SwiftKey's button: fit it to what it holds now.
            int needed = columns * cell + around;
            View anchor = heldView.get();
            // Posted: SwiftKey sizes and places the card after it has drawn what is in it.
            popup.post(() -> {
                if (action.getDrawable() != pill) return;
                width(popup, needed);
                if (anchor != null) popup.post(() -> center(popup, anchor, needed));
            });
            action.setContentDescription(isLocked ? "Unlock emoji" : "Lock emoji");
            action.setVisibility(View.VISIBLE);
            popup.findViewById(DIVIDER).setVisibility(View.INVISIBLE);
            popup.getClass().getField(popupActionName()).set(popup, (Runnable) () -> toggle(emoji));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Failures.log(failure);
        }
    }

    /** What SwiftKey's action button looked like before it became the lock button. */
    private static final class Stock {
        final Drawable image;
        final Drawable background;
        final int width;
        final int gridWidth;
        final int columns;
        final int popupWidth;

        Stock(View popup, ImageView action, GridView grid) {
            popupWidth = popup.getLayoutParams().width;
            image = action.getDrawable();
            background = action.getBackground();
            width = action.getLayoutParams().width;
            gridWidth = grid.getLayoutParams().width;
            columns = grid.getNumColumns() > 0 ? grid.getNumColumns() : 6;
        }
    }

    /** The popup view can be used again, and SwiftKey never sets its own button up again. */
    private static void restore(View popup, ImageView action, GridView grid) {
        if (!(action.getDrawable() instanceof Pill)) return;
        Stock stock = (Stock) action.getTag();
        action.setImageDrawable(stock.image);
        action.setBackground(stock.background);
        ViewGroup.LayoutParams size = action.getLayoutParams();
        size.width = stock.width;
        action.setLayoutParams(size);
        grid.setNumColumns(stock.columns);
        width(grid, stock.gridWidth);
        width(popup, stock.popupWidth);
        popup.setTranslationX(0);
    }

    /** Puts the narrower card over the held emoji, inside the screen. */
    private static void center(View popup, View anchor, int width) {
        View host = (View) popup.getParent();
        if (host == null) return;
        int[] from = new int[2];
        int[] to = new int[2];
        anchor.getLocationInWindow(from);
        host.getLocationInWindow(to);
        float left = from[0] - to[0] + (anchor.getWidth() - width) / 2f;
        popup.setTranslationX(Math.max(0, Math.min(left, host.getWidth() - width)) - popup.getLeft());
    }

    private static void width(View view, int width) {
        ViewGroup.LayoutParams size = view.getLayoutParams();
        size.width = width;
        view.setLayoutParams(size);
    }

    private static void toggle(String emoji) {
        Context context = context();
        if (context == null) return;
        List<String> locked = locked();
        if (!locked.remove(emoji)) locked.add(emoji);
        SharedPreferences.Editor editor = PatchPreferences.get(context).edit();
        editor.putString(LOCKED, String.join("\n", locked)).apply();
        held = null;
        heldVariants = null;
        View view = heldView.get();
        if (view != null) {
            ClipboardShortcuts.vibrateLikeAKey(view);
            view.invalidate();
        }
        try {
            // Tell the open Recent page its list changed, the way a newly used emoji does.
            Object store = field(recentsPage, recentsStoreName());
            call(store, storeChangedName(), 1, field(store, storeStateName()));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Failures.log(failure);
        }
    }

    private static int ink(View view) {
        // The bar is often gone while the emoji panel is up, so fall back to the last color it had.
        Integer themed = ClipboardShortcuts.savedThemeColor(view.getContext());
        if (themed != null) return themed;
        boolean night = (view.getResources().getConfiguration().uiMode & 0x30) == 0x20;
        return night ? 0xFFBDBDBD : 0xFF757575;
    }

    private abstract static class Flat extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** The popup button's padlock, on a 24 unit grid. */
    private static void padlock(Canvas canvas, Paint paint, boolean closed) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.4f);
        float lift = closed ? 0 : -2.2f;
        canvas.drawRoundRect(new RectF(5, 10, 19, 21), 2.6f, 2.6f, paint);
        canvas.drawArc(new RectF(9.2f, 4.2f + lift, 14.8f, 9.8f + lift), 180, 180, false, paint);
        canvas.drawLine(9.2f, 7 + lift, 9.2f, 10.5f, paint);
        canvas.drawLine(14.8f, 7 + lift, 14.8f, closed ? 10.5f : 7.6f + lift, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(12, 15.6f, 1.6f, paint);
    }

    /** Dark or white, whichever reads better on the theme's color. */
    private static int onColor(int color) {
        return Color.luminance(color | 0xFF000000) > 0.3f ? 0xFF261E16 : Color.WHITE;
    }

    /** A small padlock in the top corner of a locked emoji. The skin tone mark sits in the bottom one. */
    private static final class LockMark extends Flat {
        private final Object button;

        LockMark(View view, Object button) {
            this.button = button;
            paint.setColor(ink(view) | 0xFF000000);
        }

        @Override public void draw(Canvas canvas) {
            try {
                Object emoji = call(button, "getContent");
                if (emoji == null || !locked().contains(emoji)) return;
            } catch (ReflectiveOperationException | RuntimeException failure) {
                Failures.log(failure);
                return;
            }
            // 18 units tall: just under a quarter of the button.
            float unit = getBounds().height() * 0.013f;
            canvas.save();
            canvas.translate(getBounds().right - 20 * unit, getBounds().top - 2 * unit);
            canvas.scale(unit, unit);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f);
            canvas.drawRoundRect(new RectF(5, 10, 19, 21), 2.5f, 2.5f, paint);
            canvas.drawArc(new RectF(8, 3, 16, 11), 180, 180, false, paint);
            canvas.drawLine(8, 7, 8, 10, paint);
            canvas.drawLine(16, 7, 16, 10, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(12, 15.5f, 1.7f, paint);
            canvas.restore();
        }
    }

    /**
     * The popup's button: a round one in the theme's color, filled with a closed padlock to lock, outlined with an open
     * one to unlock.
     */
    private static final class Pill extends Flat {
        private final boolean locked;
        private final int color;
        private final float density;

        Pill(View view, boolean locked) {
            this.locked = locked;
            color = ink(view) | 0xFF000000;
            density = view.getResources().getDisplayMetrics().density;
        }

        // A 36 circle with 6 of margin on each side.
        @Override public int getIntrinsicWidth() { return (int) (48 * density); }
        @Override public int getIntrinsicHeight() { return (int) (36 * density); }

        @Override public void draw(Canvas canvas) {
            float x = getBounds().exactCenterX();
            float y = getBounds().exactCenterY();
            paint.setColor(color);
            paint.setStrokeWidth(1.5f * density);
            paint.setStyle(locked ? Paint.Style.STROKE : Paint.Style.FILL);
            canvas.drawCircle(x, y, 17.25f * density, paint);
            paint.setColor(locked ? color : onColor(color));
            canvas.save();
            // The padlock reaches further down than up on its grid, and further up when open.
            canvas.translate(x - 12 * density, y - (locked ? 11.4f : 12.6f) * density);
            canvas.scale(density, density);
            padlock(canvas, paint, !locked);
            canvas.restore();
        }
    }
}
