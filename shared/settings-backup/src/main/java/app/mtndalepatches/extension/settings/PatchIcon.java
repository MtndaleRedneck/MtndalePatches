package app.mtndalepatches.extension.settings;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** The icon on the Mtndale Patches row in each app's settings. */
public final class PatchIcon extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    public PatchIcon(float density) {
        this.density = density;
        paint.setColor(0xFF757575);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }
    @Override public void draw(Canvas canvas) {
        float unit = Math.min(getBounds().width(), getBounds().height()) / 24f;
        canvas.save();
        canvas.translate(getBounds().exactCenterX(), getBounds().exactCenterY());
        canvas.rotate(-45);
        paint.setStrokeWidth(1.8f * unit);
        canvas.drawRoundRect(-10.5f * unit, -4.5f * unit, 10.5f * unit, 4.5f * unit, 4.5f * unit, 4.5f * unit, paint);
        paint.setStrokeWidth(2.2f * unit);
        for (int[] dot : new int[][] {{-2, 0}, {2, 0}, {0, -2}, {0, 2}}) canvas.drawPoint(dot[0] * unit, dot[1] * unit, paint);
        canvas.restore();
    }
    @Override public int getIntrinsicWidth() { return Math.round(24 * density); }
    @Override public int getIntrinsicHeight() { return Math.round(24 * density); }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
