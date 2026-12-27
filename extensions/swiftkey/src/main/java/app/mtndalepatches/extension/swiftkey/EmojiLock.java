package app.mtndalepatches.extension.swiftkey;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;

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
 * One tab for guesses, locked emoji and recent emoji, in that order. Holding an emoji there offers to lock it,
 * using the action button SwiftKey's own skin tone popup already has.
 */
public final class EmojiLock {
    private EmojiLock() {}

    private static final String LOCKED = "locked_emoji";
    /** SwiftKey's ids for the popup's action button and its divider. */
    private static final int ACTION = 0x7f0a0196;
    private static final int DIVIDER = 0x7f0a0197;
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

    private static Context context() {
        try {
            return (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
        } catch (ReflectiveOperationException unavailable) {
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
        for (Method method : target.getClass().getMethods()) {
            if (method.getName().equals(name) && method.getParameterTypes().length == arguments.length) {
                method.setAccessible(true);
                return method.invoke(target, arguments);
            }
        }
        throw new NoSuchMethodException(name);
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
            Object guesses = null;
            Object recents = null;
            for (Object page : pages) {
                String tab = ((Enum<?>) field(page, "e")).name();
                if ("PREDICTIONS".equals(tab)) guesses = page;
                if ("RECENTS".equals(tab)) recents = page;
            }
            if (recents == null) return;
            Object recent = field(recents, "a");
            Object guess = guesses == null ? null : field(guesses, "a");
            Class<?>[] types = recent.getClass().getInterfaces();
            Object combined = Proxy.newProxyInstance(recent.getClass().getClassLoader(), types,
                    new Combined(recent, guess));
            Object behaviour = field(guesses == null ? recents : guesses, "b");
            Object page = null;
            for (java.lang.reflect.Constructor<?> constructor : recents.getClass().getConstructors()) {
                if (constructor.getParameterTypes().length != 6) continue;
                page = constructor.newInstance(combined, behaviour, field(recents, "c"), field(recents, "d"),
                        field(recents, "e"), field(recents, "f"));
            }
            if (page == null) return;
            recentsSource = field(recents, "f");
            recentsPage = recent;
            pages.set(pages.indexOf(recents), page);
            if (guesses != null) pages.remove(guesses);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Log.w("Mtndale", "Combined emoji tab unavailable", failure);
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
            switch (method.getName()) {
                case "J":
                    if (guesses != null) call(guesses, "J");
                    call(recents, "J");
                    build();
                    return null;
                case "W":
                    call(recents, "W");
                    shown = null;
                    return null;
                case "getCount":
                    if (shown == null) build();
                    return shown.size();
                case "K":
                    if (shown == null) build();
                    return shown.get((Integer) arguments[0]);
                case "Q":
                    if (shown == null) build();
                    return shown.indexOf((String) arguments[0]);
                case "p":
                    if (shown == null) build();
                    int place = places.get((Integer) arguments[0]);
                    return place < 0 ? null : call(recents, "p", place);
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

        /** One flowing list: a few suggestions, then locked, then recent. No emoji appears twice. */
        private void build() throws ReflectiveOperationException {
            List<String> result = new ArrayList<>();
            List<Integer> from = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            if (guesses != null) {
                int count = (Integer) call(guesses, "getCount");
                for (int i = 0; i < count && result.size() < SUGGESTIONS; i++) {
                    String emoji = (String) call(guesses, "K", i);
                    if (toneModel != null) emoji = (String) call(toneModel, "b", 1, emoji);
                    if (!seen.add(plain(emoji))) continue;
                    result.add(emoji);
                    from.add(-1);
                }
            }
            for (String emoji : locked()) {
                if (!seen.add(plain(emoji))) continue;
                result.add(emoji);
                from.add(-1);
            }
            int count = (Integer) call(recents, "getCount");
            for (int i = 0; i < count; i++) {
                String emoji = (String) call(recents, "K", i);
                if (!seen.add(plain(emoji))) continue;
                result.add(emoji);
                from.add(i);
            }
            places = from;
            shown = result;
        }
    }

    /** The emoji without its skin tone and presentation marks, so one emoji is known in any of its forms. */
    private static String plain(String emoji) {
        return emoji.replaceAll("[\\x{1F3FB}-\\x{1F3FF}\\x{FE0F}]", "");
    }

    /** Runs each time SwiftKey sets up an emoji button: marks locked emoji on the combined tab. */
    public static void bind(View view, Object button, Object source) {
        try {
            boolean lockable = recentsSource != null && source == recentsSource;
            view.setTag(ACTION, lockable);
            // Whether it is locked is read when drawn: the button's emoji can still change after this.
            // The background, because SwiftKey uses the foreground for its skin tone mark.
            if (lockable) view.setBackground(new LockMark(view, button));
            else if (view.getBackground() instanceof LockMark) view.setBackground(null);
        } catch (RuntimeException failure) {
            Log.w("Mtndale", "Emoji lock mark failed", failure);
        }
    }

    private static boolean lockable(Object button) {
        try {
            return Boolean.TRUE.equals(((View) call(button, "getView")).getTag(ACTION));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return false;
        }
    }

    /** SwiftKey only opens the popup for emoji with skin tones. On the combined tab every emoji opens it. */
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
        } catch (ReflectiveOperationException | RuntimeException failure) {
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
     * Runs before the popup draws a state. Notes whether it is the popup of the emoji held on the combined tab, and
     * whether it has its own action (removing a suggested emoji), which is left alone.
     */
    public static void popupState(Object state) {
        popupEmoji = null;
        try {
            if (heldVariants != null && field(state, "k") == heldVariants) popupEmoji = held;
            ownAction = field(state, "n") != null;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            ownAction = true;
        }
    }

    /** Runs after the popup draws its state: shows the lock button for an emoji held on the combined tab. */
    public static void popup(View popup) {
        try {
            String emoji = popupEmoji;
            ImageView action = popup.findViewById(ACTION);
            if (emoji == null || ownAction) {
                // The popup view can be used again, and SwiftKey never sets its own button icon again.
                if (action.getDrawable() instanceof Padlock) action.setImageDrawable((Drawable) action.getTag());
                return;
            }
            if (!(action.getDrawable() instanceof Padlock)) action.setTag(action.getDrawable());
            boolean isLocked = locked().contains(emoji);
            action.setImageDrawable(new Padlock(popup, isLocked));
            action.setContentDescription(isLocked ? "Unlock emoji" : "Lock emoji");
            action.setVisibility(View.VISIBLE);
            popup.findViewById(DIVIDER).setVisibility(View.VISIBLE);
            popup.getClass().getField("m").set(popup, (Runnable) () -> toggle(emoji));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Log.w("Mtndale", "Emoji lock button failed", failure);
        }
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
        try {
            // Tell the open Recent page its list changed, the way a newly used emoji does.
            Object store = field(recentsPage, "a");
            call(store, "f", 1, field(store, "f"));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Log.w("Mtndale", "Emoji tab not refreshed", failure);
        }
    }

    private static int ink(View view) {
        Integer themed = ClipboardShortcuts.themeColor();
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

    /** The padlock shapes on a 24 unit grid, shared by the popup button and the mark on a locked emoji. */
    private static void padlock(Canvas canvas, Paint paint, boolean closed) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f);
        canvas.drawRoundRect(new RectF(5, 10, 19, 21), 2.5f, 2.5f, paint);
        canvas.drawArc(new RectF(8, 3, 16, 11), 180, 180, false, paint);
        canvas.drawLine(8, 7, 8, 10, paint);
        if (!closed) canvas.drawLine(16, 7, 16, 10, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(12, 15.5f, 1.7f, paint);
    }

    /** A small padlock in the top corner of a locked emoji. The skin tone mark sits in the bottom one. */
    private static final class LockMark extends Flat {
        private final Object button;
        LockMark(View view, Object button) {
            this.button = button;
            paint.setColor(ink(view));
        }
        @Override public void draw(Canvas canvas) {
            try {
                Object emoji = call(button, "getContent");
                if (emoji == null || !locked().contains(emoji)) return;
            } catch (ReflectiveOperationException | RuntimeException failure) {
                return;
            }
            // 18 units tall: just under a quarter of the button.
            float unit = getBounds().height() * 0.013f;
            canvas.save();
            canvas.translate(getBounds().right - 20 * unit, getBounds().top - 2 * unit);
            canvas.scale(unit, unit);
            padlock(canvas, paint, true);
            canvas.restore();
        }
    }

    /** An open padlock to lock, a closed one to unlock. */
    private static final class Padlock extends Flat {
        private final boolean closed;
        private final int size;

        Padlock(View view, boolean locked) {
            closed = locked;
            size = (int) (24 * view.getResources().getDisplayMetrics().density);
            paint.setColor(ink(view));
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }

        @Override public void draw(Canvas canvas) {
            float unit = Math.min(getBounds().width(), getBounds().height()) / 24f;
            canvas.save();
            canvas.translate(getBounds().exactCenterX() - 12 * unit, getBounds().exactCenterY() - 12 * unit);
            canvas.scale(unit, unit);
            padlock(canvas, paint, closed);
            canvas.restore();
        }
    }
}
