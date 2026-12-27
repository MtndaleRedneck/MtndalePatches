/*
 * SPDX-License-Identifier: GPL-3.0-only
 */

package app.fakh.extension.github;

import app.mtndalepatches.extension.settings.Failures;
import android.app.Activity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.WebView;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.WeakHashMap;

import app.fakh.extension.shared.Features;

/**
 * A sideways swipe on a screen of the portrait bottom bar opens the tab beside it. It wraps the window's callback, as
 * the slide along the bar does. A swipe is taken only once it is clearly sideways, and then the app gets a cancel, so
 * the row under the finger is not opened. It is left to the app when it starts at a screen edge, on the bar, on
 * anything that scrolls sideways or on a web page, and on the Inbox tab, whose rows have their own swipes.
 */
final class TabSwipe {
    static final String KEY = "fakh_swipe_tabs";

    /** The system's back gesture starts at the sides of the screen. */
    private static final int EDGE_DP = 32;
    private static final int TRAVEL_DP = 96;
    private static final int IDLE = 0;
    private static final int WATCHING = 1;
    private static final int SWIPING = 2;
    /** A second finger joined a swipe: the rest of the gesture is still kept from the app, and no tab opens. */
    private static final int DROPPED = 3;

    private static final WeakHashMap<Window, Boolean> installed = new WeakHashMap<>();

    private final View bar;
    private final View screen;
    private final ViewGroup content;
    private final int layers;
    private final float slop;
    private final float density;
    private final int[] place = new int[2];
    private int state = IDLE;
    private float downX;
    private float downY;

    private TabSwipe(View bar, View screen, ViewGroup content) {
        this.bar = bar;
        this.screen = screen;
        this.content = content;
        // A sheet of this patch set is added over the content; while one is up, nothing is swiped.
        this.layers = content.getChildCount();
        this.slop = ViewConfiguration.get(bar.getContext()).getScaledTouchSlop();
        this.density = bar.getResources().getDisplayMetrics().density;
    }

    static void install(Activity activity, View bar) {
        Window window = activity.getWindow();
        if (installed.containsKey(window)) return;
        View screen = activity.findViewById(activity.getResources().getIdentifier(
                "nav_host_fragment", "id", activity.getPackageName()));
        View content = activity.findViewById(android.R.id.content);
        Window.Callback inner = window.getCallback();
        if (screen == null || !(content instanceof ViewGroup) || inner == null) return;
        TabSwipe swipe = new TabSwipe(bar, screen, (ViewGroup) content);
        installed.put(window, Boolean.TRUE);
        window.setCallback((Window.Callback) Proxy.newProxyInstance(TabSwipe.class.getClassLoader(),
                new Class<?>[] {Window.Callback.class}, (proxy, method, args) -> {
                    if (args != null && args.length == 1 && args[0] instanceof MotionEvent
                            && "dispatchTouchEvent".equals(method.getName())) {
                        boolean kept;
                        try {
                            kept = swipe.onTouch((MotionEvent) args[0], inner);
                        } catch (Throwable failure) {
                            Failures.log(failure);
                            swipe.state = IDLE;
                            kept = false;
                        }
                        if (kept) return Boolean.TRUE;
                    }
                    try {
                        return method.invoke(inner, args);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause() == null ? failure : failure.getCause();
                    }
                }));
    }

    /** Follows {@code event} and answers whether it is kept from the app, which {@code inner} passes touches to. */
    private boolean onTouch(MotionEvent event, Window.Callback inner) {
        float x = event.getRawX();
        float y = event.getRawY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                state = canStart(x, y) ? WATCHING : IDLE;
                downX = x;
                downY = y;
                return false;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (state == WATCHING) state = IDLE;
                if (state == SWIPING) state = DROPPED;
                return state == DROPPED;
            case MotionEvent.ACTION_MOVE:
                if (state == SWIPING || state == DROPPED) return true;
                if (state != WATCHING) return false;
                float dx = x - downX;
                float dy = y - downY;
                boolean held = event.getEventTime() - event.getDownTime() >= ViewConfiguration.getLongPressTimeout();
                if (held || Math.abs(dy) > slop && Math.abs(dy) >= Math.abs(dx)) {
                    state = IDLE;
                    return false;
                }
                if (Math.abs(dx) <= 2 * slop || Math.abs(dx) <= 2 * Math.abs(dy)) return false;
                // Asked here, after the app saw the finger go down: Compose answers for the spot last pressed.
                if (neighbour(dx) < 0 || scrollsSideways(content, downX, downY)) {
                    state = IDLE;
                    return false;
                }
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                inner.dispatchTouchEvent(cancel);
                cancel.recycle();
                state = SWIPING;
                return true;
            case MotionEvent.ACTION_UP:
                if (state != SWIPING) {
                    boolean dropped = state == DROPPED;
                    state = IDLE;
                    return dropped;
                }
                state = IDLE;
                float travel = x - downX;
                if (Math.abs(travel) >= Math.min(TRAVEL_DP * density, content.getWidth() / 4f)) {
                    int next = neighbour(travel);
                    if (next >= 0) NavigationBar.openTab(next);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                boolean kept = state == SWIPING || state == DROPPED;
                state = IDLE;
                return kept;
            default:
                return state == SWIPING || state == DROPPED;
        }
    }

    private boolean canStart(float x, float y) {
        if (!Features.on(KEY) || !bar.isAttachedToWindow() || !bar.isShown()) return false;
        if (content.getChildCount() != layers || NavigationBar.onInbox()) return false;
        content.getLocationOnScreen(place);
        float edge = EDGE_DP * density;
        if (x < place[0] + edge || x > place[0] + content.getWidth() - edge) return false;
        bar.getLocationOnScreen(place);
        float barTop = place[1] + bar.getPaddingTop();
        return y < barTop && contains(screen, x, y);
    }

    /** The tab a finger moving {@code dx} goes to, or -1 past either end. Moving left goes to the next one. */
    private int neighbour(float dx) {
        boolean forward = bar.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? dx > 0 : dx < 0;
        return NavigationBar.besideSelected(forward ? 1 : -1);
    }

    private boolean contains(View view, float x, float y) {
        view.getLocationOnScreen(place);
        return x >= place[0] && x < place[0] + view.getWidth() && y >= place[1] && y < place[1] + view.getHeight();
    }

    private boolean scrollsSideways(View view, float x, float y) {
        if (view.getVisibility() != View.VISIBLE || !contains(view, x, y)) return false;
        if (view instanceof WebView || view.canScrollHorizontally(-1) || view.canScrollHorizontally(1)) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (scrollsSideways(group.getChildAt(i), x, y)) return true;
            }
        }
        return false;
    }
}
