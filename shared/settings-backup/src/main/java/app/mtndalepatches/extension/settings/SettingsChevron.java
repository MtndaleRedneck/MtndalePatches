package app.mtndalepatches.extension.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** The app settings' plain chevron, sideways for rows and down for dropdowns; decorative, never a focus stop. */
public final class SettingsChevron extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private final boolean down;

    public SettingsChevron(Context context, int color) {
        this(context, color, false);
    }

    public SettingsChevron(Context context, int color, boolean down) {
        super(context);
        this.down = down;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        arrow.moveTo(9f, 5f);
        arrow.lineTo(16f, 12f);
        arrow.lineTo(9f, 19f);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight());
        canvas.save();
        canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
        canvas.scale(size / 24f, size / 24f);
        if (down) {
            canvas.rotate(90f, 12f, 12f);
        } else if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
            canvas.translate(24f, 0);
            canvas.scale(-1f, 1f);
        }
        canvas.drawPath(arrow, paint);
        canvas.restore();
    }
}
