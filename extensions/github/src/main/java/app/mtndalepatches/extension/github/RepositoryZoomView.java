package app.mtndalepatches.extension.github;

import android.content.Context;
import android.graphics.Canvas;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;

/** Local transform of the stock image drawable. No separate request or account path. */
public final class RepositoryZoomView extends ImageView {
    private static final float MAX_ZOOM = 4f;
    private static final int ZOOM_IN = 0x03f0a121;
    private static final int ZOOM_OUT = 0x03f0a122;
    private float zoom = 1f, offsetX, offsetY;
    private final ScaleGestureDetector pinch;
    private final GestureDetector gesture;

    public RepositoryZoomView(Context context) {
        super(context);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector detector) {
                if (getDrawable() == null) return false;
                blockParent(true);
                return true;
            }
            @Override public boolean onScale(ScaleGestureDetector detector) {
                zoomAt(zoom * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
        pinch.setStylusScaleEnabled(false);
        gesture = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (getDrawable() == null) return false;
                zoomAt(zoom > 1f ? 1f : 2f, e.getX(), e.getY());
                return true;
            }
            @Override public boolean onScroll(MotionEvent first, MotionEvent current, float dx, float dy) {
                if (zoom <= 1f || pinch.isInProgress() || current.getPointerCount() > 1) return false;
                offsetX -= dx;
                offsetY -= dy;
                clampOffsets();
                invalidate();
                return true;
            }
        });
        gesture.setIsLongpressEnabled(false);
    }

    private void blockParent(boolean block) {
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(block);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (getDrawable() == null || !LocalOptions.repositoryZoom()) return super.onTouchEvent(event);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_POINTER_DOWN || (action == MotionEvent.ACTION_DOWN && zoom > 1f)) blockParent(true);
        pinch.onTouchEvent(event);
        gesture.onTouchEvent(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) blockParent(false);
        return true;
    }

    private void zoomAt(float value, float x, float y) {
        if (!Float.isFinite(value) || !Float.isFinite(x) || !Float.isFinite(y)) return;
        float next = Math.max(1f, Math.min(MAX_ZOOM, value));
        float ratio = next / zoom;
        offsetX = x - (x - offsetX) * ratio;
        offsetY = y - (y - offsetY) * ratio;
        zoom = next;
        clampOffsets();
        invalidate();
    }

    private void clampOffsets() {
        offsetX = Math.max(getWidth() * (1f - zoom), Math.min(0f, offsetX));
        offsetY = Math.max(getHeight() * (1f - zoom), Math.min(0f, offsetY));
    }

    @Override protected void onSizeChanged(int w, int h, int previousW, int previousH) {
        super.onSizeChanged(w, h, previousW, previousH);
        zoom = 1f;
        offsetX = offsetY = 0f;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (zoom == 1f) {
            super.onDraw(canvas);
            return;
        }
        int checkpoint = canvas.save();
        canvas.clipRect(0, 0, getWidth(), getHeight());
        canvas.translate(offsetX, offsetY);
        canvas.scale(zoom, zoom);
        super.onDraw(canvas);
        canvas.restoreToCount(checkpoint);
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (getDrawable() == null || !LocalOptions.repositoryZoom()) return;
        if (zoom < MAX_ZOOM) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(ZOOM_IN, "Zoom in"));
        if (zoom > 1f) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(ZOOM_OUT, "Zoom out"));
    }

    @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (getDrawable() != null && (action == ZOOM_IN || action == ZOOM_OUT)) {
            zoomAt(zoom * (action == ZOOM_IN ? 2f : 0.5f), getWidth() * 0.5f, getHeight() * 0.5f);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }
}
