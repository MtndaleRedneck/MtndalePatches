package app.mtndalepatches.extension.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** The app settings' white right chevron; decorative, never a second focus stop. */
public final class SettingsChevron extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();

    public SettingsChevron(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        arrow.moveTo(8.59f, 16.59f);
        arrow.lineTo(13.17f, 12f);
        arrow.lineTo(8.59f, 7.41f);
        arrow.lineTo(10f, 6f);
        arrow.lineTo(16f, 12f);
        arrow.lineTo(10f, 18f);
        arrow.close();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight());
        canvas.save();
        canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
        canvas.scale(size / 24f, size / 24f);
        paint.setColor(0xFF40566C);
        canvas.drawCircle(12f, 12f, 10f, paint);
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
            canvas.translate(24f, 0);
            canvas.scale(-1f, 1f);
        }
        paint.setColor(Color.WHITE);
        canvas.drawPath(arrow, paint);
        canvas.restore();
    }
}
