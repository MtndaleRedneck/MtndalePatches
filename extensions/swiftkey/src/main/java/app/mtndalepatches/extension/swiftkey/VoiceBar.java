package app.mtndalepatches.extension.swiftkey;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;

import app.mtndalepatches.extension.settings.Failures;
import app.mtndalepatches.extension.swiftkey.tidy.Dictation;
import app.mtndalepatches.extension.swiftkey.voice.Store;
import app.mtndalepatches.extension.swiftkey.voice.VoiceService;

/**
 * What the voice row shows in place of SwiftKey's mic, in the keyboard theme's colors: a pill with the sound of
 * the voice while listening (still dots when quiet), "Writing" while the last words are on their way, and a small
 * mic otherwise. A tap anywhere on it is a tap on SwiftKey's own mic, which stays in its place, unseen.
 *
 * Two extras, both off until switched on: a pause button beside stop, and holding the pill to talk.
 */
public final class VoiceBar extends View {
    private static final int IDLE = 0, LISTENING = 1, WRITING = 2, PAUSED = 3;
    private static final int BARS = 27;

    private static int state = IDLE;
    private static long writingSince;
    /** The pill is being held to talk; let go before listening began, it stops as soon as it does. */
    private static boolean holding;
    /**
     * A hold let go before listening began belongs to the start it asked for: the first recognizer set up after
     * it. It waits for that start however long it takes, and any later start drops it.
     */
    private static boolean awaiting, letGo;
    /** Counts SwiftKey's recognizer set ups; holdStart is the one the current hold asked for, or zero. */
    private static int starts, holdStart;
    private static final float[] levels = new float[BARS];
    private static WeakReference<VoiceBar> shown = new WeakReference<>(null);

    private final View mic;
    private final View status;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private TidyLook look;
    private boolean pressed;
    private final Runnable hold = this::held;

    private VoiceBar(Context context, View panel, View mic, View status) {
        super(context);
        this.mic = mic;
        this.status = status;
        look = TidyLook.of(context, panel, null);
        setContentDescription("Voice typing");
    }

    /** Puts the pill over a newly built voice panel. Without SwiftKey's mic there, the panel is left alone. */
    static void add(View panel, View mic, View status) {
        if (!(panel instanceof ViewGroup) || mic == null) return;
        ViewGroup group = (ViewGroup) panel;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i) instanceof VoiceBar) {
                apply(Dictation.shows(Store.fresh(panel.getContext())));
                return;
            }
        }
        try {
            VoiceBar bar = new VoiceBar(panel.getContext(), panel, mic, status);
            // No size of its own, so the panel keeps its height; it is laid over the panel after each layout.
            panel.addOnLayoutChangeListener((view, left, top, right, bottom, l, t, r, b) -> bar.cover(right - left, bottom - top));
            group.addView(bar, new ViewGroup.LayoutParams(0, 0));
            shown = new WeakReference<>(bar);
            apply(Dictation.shows(Store.fresh(panel.getContext())));
        } catch (RuntimeException failure) {
            Failures.log(failure);
        }
    }

    /** Let go: stop now, or as soon as listening begins. */
    private void release() {
        removeCallbacks(hold);
        if (!holding) return;
        holding = false;
        letGo = !stop() && state != WRITING;
    }

    /** SwiftKey is setting up a recognizer. */
    public static void starting() {
        starts++;
        if (awaiting) holdStart = starts;
        else letGo = false;
        awaiting = false;
    }

    /** Another editor: a hold already let go was made for the one before. A finger still down keeps its hold. */
    public static void editorChanged() {
        if (!holding) forgetHold();
    }

    private static void forgetHold() {
        holding = awaiting = letGo = false;
        holdStart = 0;
    }

    @Override protected void onDetachedFromWindow() {
        release();
        super.onDetachedFromWindow();
    }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        // Also called while the view is being built, before there is anything to release.
        if (visibility != VISIBLE) release();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) release();
    }

    private void held() {
        if (!pressed || state != IDLE) return;
        holding = true;
        letGo = false;
        awaiting = true;
        holdStart = 0;
        TidyLook.buzz(this);
        mic.performClick();
    }

    private void cover(int width, int height) {
        if (getVisibility() == GONE) return;
        measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        layout(0, 0, width, height);
    }

    /** Nothing unless told an exact size: a View would otherwise take all the room offered and stretch the panel. */
    @Override protected void onMeasure(int width, int height) {
        setMeasuredDimension(MeasureSpec.getMode(width) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(width) : 0,
                MeasureSpec.getMode(height) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(height) : 0);
    }

    /** The switch may change under a panel already built: the pill, or SwiftKey's own mic. */
    public static void apply(boolean on) {
        VoiceBar bar = shown.get();
        if (bar == null) return;
        bar.setVisibility(on ? VISIBLE : GONE);
        bar.mic.setAlpha(on ? 0f : 1f);
        bar.mic.setClickable(!on);
    }

    /** True while the pill is on screen, so buttons beside it must not cover it. */
    public static boolean showing() {
        VoiceBar bar = shown.get();
        return bar != null && bar.isShown();
    }

    public static void listening() {
        java.util.Arrays.fill(levels, 0);
        set(LISTENING);
        VoiceBar bar = shown.get();
        // Posted: SwiftKey is still in its own "ready" call here.
        if (letGo && holdStart == starts && bar != null) bar.post(bar::stop);
        letGo = false;
    }

    /** The voice's level, about thirty times a second; nothing above zero means quiet. */
    public static void level(float level) {
        if (state != LISTENING) return;
        System.arraycopy(levels, 1, levels, 0, BARS - 1);
        levels[BARS - 1] = Math.max(0, Math.min(10, level)) / 10f;
        redraw();
    }

    /** The dictation is over, however it ended. */
    public static void ended() {
        // A recognizer thrown away to make room for the hold's own start says nothing about that hold.
        if (!awaiting) forgetHold();
        set(IDLE);
    }

    private static void set(int next) {
        state = next;
        redraw();
    }

    private static void redraw() {
        VoiceBar bar = shown.get();
        if (bar != null) bar.invalidate();
    }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }

    /** An error line SwiftKey is writing keeps its room. */
    private boolean aside() { return status != null && status.getWidth() > 0; }

    private void place() {
        float width = dp(state == IDLE ? 64 : pausable() ? 248 : 216), height = dp(state == IDLE ? 30 : 32);
        float x = getWidth() / 2f, y = getHeight() / 2f;
        box.set(x - width / 2, y - height / 2, x + width / 2, y + height / 2);
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        // Read again here: the row has its theme's background by now.
        if (getParent() instanceof View) look = TidyLook.of(getContext(), (View) getParent(), null);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (aside()) return;
        place();
        float x = box.centerX(), y = box.centerY(), round = box.height() / 2;
        int ink = TidyLook.ink(look.accent);
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.ROUND);
        if (state == WRITING) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.5f));
            paint.setColor(look.accent);
            canvas.drawRoundRect(box, round, round, paint);
            paint.setStrokeWidth(dp(2.5f));
            float ring = dp(8), left = x - dp(46);
            float turned = SystemClock.uptimeMillis() % 1000 * 0.36f;
            canvas.drawArc(left - ring, y - ring, left + ring, y + ring, turned, 260, false, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(look.ink);
            paint.setTextSize(dp(15));
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            canvas.drawText("Writing\u2026", left + dp(20), y + dp(5), paint);
            postInvalidateOnAnimation();
            return;
        }
        paint.setColor(look.accent);
        canvas.drawRoundRect(box, round, round, paint);
        paint.setColor(ink);
        if (state == PAUSED) {
            float side = dp(5), stop = box.right - dp(18), play = box.right - dp(52);
            android.graphics.Path triangle = new android.graphics.Path();
            triangle.moveTo(play - dp(4), y - dp(7));
            triangle.lineTo(play + dp(7), y);
            triangle.lineTo(play - dp(4), y + dp(7));
            triangle.close();
            canvas.drawPath(triangle, paint);
            canvas.drawRoundRect(stop - side, y - side, stop + side, y + side, dp(2), dp(2), paint);
            paint.setTextSize(dp(15));
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            canvas.drawText("Paused", box.left + dp(16), y + dp(5), paint);
            return;
        }
        if (state == LISTENING) {
            boolean pausable = pausable();
            float start = box.left + dp(16), step = (box.width() - dp(pausable ? 88 : 54)) / (BARS - 1);
            if (pausable) {
                float at = box.right - dp(52);
                paint.setStrokeWidth(dp(3.5f));
                canvas.drawLine(at - dp(3.5f), y - dp(5), at - dp(3.5f), y + dp(5), paint);
                canvas.drawLine(at + dp(3.5f), y - dp(5), at + dp(3.5f), y + dp(5), paint);
            }
            paint.setStrokeWidth(dp(3));
            for (int i = 0; i < BARS; i++) {
                float half = dp(9) * levels[i];
                float at = start + i * step;
                if (half < dp(1)) canvas.drawCircle(at, y, dp(1.5f), paint);
                else canvas.drawLine(at, y - half, at, y + half, paint);
            }
            float side = dp(5), stop = box.right - dp(18);
            canvas.drawRoundRect(stop - side, y - side, stop + side, y + side, dp(2), dp(2), paint);
            return;
        }
        canvas.drawRoundRect(x - dp(3.5f), y - dp(9), x + dp(3.5f), y + dp(2), dp(3.5f), dp(3.5f), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        canvas.drawArc(x - dp(7), y - dp(7), x + dp(7), y + dp(6), 0, 180, false, paint);
        canvas.drawLine(x, y + dp(6), x, y + dp(9), paint);
    }

    private boolean tapped() {
        // While the last words are on their way another tap would throw them away, unless it has taken too long.
        if (state == WRITING && SystemClock.uptimeMillis() - writingSince < 5000) return true;
        if (stop()) return true;
        // A tap is a start of its own: a hold that never got a recognizer must not claim it.
        if (awaiting) forgetHold();
        return mic.performClick();
    }

    private boolean stop() {
        if ((state != LISTENING && state != PAUSED) || !Dictation.finish()) return false;
        writingSince = SystemClock.uptimeMillis();
        set(WRITING);
        return true;
    }

    private boolean pausable() {
        return Build.VERSION.SDK_INT >= 33 && PatchPreferences.get(getContext()).getBoolean(PatchPreferences.VOICE_PAUSE, false);
    }

    private void pause(boolean paused) {
        getContext().sendBroadcast(new Intent(VoiceService.PAUSE).setPackage(getContext().getPackageName())
                .putExtra(VoiceService.PAUSED, paused));
        java.util.Arrays.fill(levels, 0);
        set(paused ? PAUSED : LISTENING);
    }

    /** A tap left of stop: pause while listening (on the button), carry on while paused (anywhere there). */
    private boolean pauseTap(float x) {
        boolean leftOfStop = x < box.right - dp(35);
        if (state == PAUSED && leftOfStop) pause(false);
        else if (state == LISTENING && pausable() && leftOfStop && x > box.right - dp(70)) pause(true);
        else return false;
        TidyLook.buzz(this);
        return true;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent event) {
        place();
        // A small oval is still an easy target.
        boolean on = !aside() && event.getY() >= 0 && event.getY() <= getHeight()
                && event.getX() >= box.left - dp(4) && event.getX() <= box.right + dp(4);
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            pressed = on;
            if (on && state == IDLE
                    && PatchPreferences.get(getContext()).getBoolean(PatchPreferences.VOICE_HOLD, false))
                postDelayed(hold, ViewConfiguration.getLongPressTimeout());
            return on;
        }
        int action = event.getActionMasked();
        // A finger that slides off before the hold begins is not holding to talk.
        if (action == MotionEvent.ACTION_MOVE && !holding && !on) removeCallbacks(hold);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(hold);
            if (holding) {
                release();
                pressed = false;
                return true;
            }
        }
        if (action == MotionEvent.ACTION_UP && pressed && on && !pauseTap(event.getX())) performClick();
        return pressed;
    }

    @Override public boolean performClick() {
        super.performClick();
        TidyLook.buzz(this);
        return tapped();
    }
}
