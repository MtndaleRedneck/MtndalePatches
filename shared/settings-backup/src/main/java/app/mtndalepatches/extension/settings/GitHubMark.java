package app.mtndalepatches.extension.settings;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/**
 * GitHub's mark, unaltered, for the button that links to the repository. The path is mark-github-24.svg from
 * github.com/primer/octicons (MIT). The mark is a trademark of GitHub, Inc. See NOTICE.
 */
final class GitHubMark extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    /** GitHub allows the mark in white or black. */
    GitHubMark(int color) {
        paint.setColor(color);
        path.moveTo(10.226f, 17.284f);
        path.cubicTo(7.261f, 16.924f, 5.172f, 14.791f, 5.172f, 12.028f);
        path.cubicTo(5.172f, 10.905f, 5.576f, 9.692f, 6.25f, 8.884f);
        path.cubicTo(5.958f, 8.143f, 6.003f, 6.57f, 6.34f, 5.919f);
        path.cubicTo(7.238f, 5.807f, 8.451f, 6.279f, 9.17f, 6.929f);
        path.cubicTo(10.023f, 6.66f, 10.922f, 6.525f, 12.023f, 6.525f);
        path.cubicTo(13.123f, 6.525f, 14.022f, 6.66f, 14.83f, 6.907f);
        path.cubicTo(15.526f, 6.278f, 16.762f, 5.807f, 17.66f, 5.919f);
        path.cubicTo(17.975f, 6.525f, 18.02f, 8.098f, 17.727f, 8.861f);
        path.cubicTo(18.447f, 9.715f, 18.828f, 10.861f, 18.828f, 12.028f);
        path.cubicTo(18.828f, 14.791f, 16.739f, 16.88f, 13.73f, 17.262f);
        path.cubicTo(14.493f, 17.756f, 15.01f, 18.834f, 15.01f, 20.069f);
        path.lineTo(15.01f, 22.405f);
        path.cubicTo(15.01f, 23.079f, 15.571f, 23.461f, 16.245f, 23.191f);
        path.cubicTo(20.311f, 21.641f, 23.5f, 17.576f, 23.5f, 12.545f);
        path.cubicTo(23.5f, 6.188f, 18.334f, 1f, 11.978f, 1f);
        path.cubicTo(5.62f, 1f, 0.5f, 6.188f, 0.5f, 12.545f);
        path.cubicTo(0.5f, 17.531f, 3.667f, 21.665f, 7.935f, 23.214f);
        path.cubicTo(8.541f, 23.439f, 9.125f, 23.034f, 9.125f, 22.428f);
        path.lineTo(9.125f, 20.63f);
        path.cubicTo(8.783f, 20.773f, 8.417f, 20.849f, 8.047f, 20.854f);
        path.cubicTo(6.564f, 20.854f, 5.688f, 20.046f, 5.06f, 18.541f);
        path.cubicTo(4.813f, 17.934f, 4.543f, 17.575f, 4.026f, 17.508f);
        path.cubicTo(3.756f, 17.485f, 3.667f, 17.373f, 3.667f, 17.238f);
        path.cubicTo(3.667f, 16.968f, 4.117f, 16.767f, 4.565f, 16.767f);
        path.cubicTo(5.217f, 16.767f, 5.778f, 17.171f, 6.362f, 18.002f);
        path.cubicTo(6.812f, 18.653f, 7.283f, 18.945f, 7.845f, 18.945f);
        path.cubicTo(8.406f, 18.945f, 8.765f, 18.743f, 9.282f, 18.226f);
        path.cubicTo(9.664f, 17.845f, 9.956f, 17.508f, 10.226f, 17.283f);
    }

    @Override public void draw(Canvas canvas) {
        canvas.save();
        canvas.translate(getBounds().left, getBounds().top);
        canvas.scale(getBounds().width() / 24f, getBounds().height() / 24f);
        canvas.drawPath(path, paint);
        canvas.restore();
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
