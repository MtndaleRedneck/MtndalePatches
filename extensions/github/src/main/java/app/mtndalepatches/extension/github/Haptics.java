package app.mtndalepatches.extension.github;

import app.mtndalepatches.extension.settings.Failures;
import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;

/**
 * A light vibration when something is tapped. GitHub draws with two toolkits: Compose clicks report through
 * {@link #composeTap}, and taps on ordinary views are read from the window's touches. The phone's own touch
 * feedback setting still applies.
 */
public final class Haptics {
    private static WeakReference<Activity> front = new WeakReference<>(null);

    private Haptics() {}

    /** Called where Compose runs the click of anything clickable. */
    public static void composeTap() {
        try {
            Activity activity = front.get();
            if (activity != null && LocalOptions.haptics()) buzz(activity.getWindow().getDecorView());
        } catch (RuntimeException unavailable) {
            Failures.log(unavailable);
            // A missed vibration is better than a lost tap.
        }
    }

    private static void buzz(View view) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    static void watch(Application application) {
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity activity, Bundle state) { }
            @Override public void onActivityStarted(Activity activity) { }
            @Override public void onActivityResumed(Activity activity) {
                front = new WeakReference<>(activity);
                if (LocalOptions.haptics()) listen(activity.getWindow()); // off leaves the window as it was
            }
            @Override public void onActivityPaused(Activity activity) { }
            @Override public void onActivityStopped(Activity activity) { }
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
            @Override public void onActivityDestroyed(Activity activity) { }
        });
    }

    private static final Object WRAPPED = new Object();
    private static final int TAG = 0x4d54_4801;

    /** Wraps the window's callback once, passing every call through, to see taps on ordinary views. */
    private static void listen(Window window) {
        View decor = window.getDecorView();
        Window.Callback original = window.getCallback();
        if (original == null || decor.getTag(TAG) == WRAPPED) return;
        decor.setTag(TAG, WRAPPED);
        float slop = ViewConfiguration.get(decor.getContext()).getScaledTouchSlop();
        float[] down = new float[2];
        boolean[] moved = new boolean[1];
        window.setCallback((Window.Callback) Proxy.newProxyInstance(Haptics.class.getClassLoader(),
                new Class<?>[] {Window.Callback.class}, (proxy, method, args) -> {
                    if (method.getName().equals("equals")) return proxy == args[0];
                    if (method.getName().equals("dispatchTouchEvent")) {
                        MotionEvent event = (MotionEvent) args[0];
                        int action = event.getActionMasked();
                        if (action == MotionEvent.ACTION_DOWN) {
                            down[0] = event.getX();
                            down[1] = event.getY();
                            moved[0] = false;
                        } else if (Math.abs(event.getX() - down[0]) > slop || Math.abs(event.getY() - down[1]) > slop) {
                            moved[0] = true;
                        }
                        if (action == MotionEvent.ACTION_UP && !moved[0] && LocalOptions.haptics()
                                && event.getEventTime() - event.getDownTime() < ViewConfiguration.getLongPressTimeout()) {
                            try {
                                if (clickableView(decor, event.getRawX(), event.getRawY())) buzz(decor);
                            } catch (RuntimeException unavailable) {
                                Failures.log(unavailable);
                                // The touch still goes through below.
                            }
                        }
                    }
                    try {
                        return method.invoke(original, args);
                    } catch (InvocationTargetException thrown) {
                        throw thrown.getCause();
                    }
                }));
    }

    /** Whether an ordinary clickable view is under the point. Compose areas are left to {@link #composeTap}. */
    private static boolean clickableView(View view, float x, float y) {
        if (view.getVisibility() != View.VISIBLE) return false;
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        if (x < at[0] || y < at[1] || x >= at[0] + view.getWidth() || y >= at[1] + view.getHeight()) return false;
        if (view.getClass().getName().endsWith("AndroidComposeView")) return false;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View child = group.getChildAt(i);
                if (containsCompose(child, x, y)) return false;
                if (clickableView(child, x, y)) return true;
            }
        }
        return view.isClickable() && view.isEnabled();
    }

    private static boolean containsCompose(View view, float x, float y) {
        if (view.getVisibility() != View.VISIBLE) return false;
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        if (x < at[0] || y < at[1] || x >= at[0] + view.getWidth() || y >= at[1] + view.getHeight()) return false;
        if (view.getClass().getName().endsWith("AndroidComposeView")) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (containsCompose(group.getChildAt(i), x, y)) return true;
        }
        return false;
    }
}
